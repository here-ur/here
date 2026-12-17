import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync, readdirSync } from "node:fs";
import { PGlite } from "@electric-sql/pglite";
import { vector } from "@electric-sql/pglite-pgvector";
import { pgcrypto } from "@electric-sql/pglite/contrib/pgcrypto";

const dir = new URL("../../supabase/migrations/", import.meta.url);
const files = readdirSync(dir).filter(f => f.endsWith(".sql") && !f.includes("cron")).sort();

async function database(devWorkerAlreadyRunning: boolean) {
  const db = new PGlite({ extensions: { vector, pgcrypto } });
  await db.exec(`
    create role anon; create role authenticated;
    create schema auth; create schema extensions;
    create function auth.uid() returns uuid language sql stable as $$ select nullif(current_setting('request.jwt.claim.sub',true),'')::uuid $$;
    grant usage on schema auth,public,extensions to authenticated,anon;
    create table auth.users (id uuid primary key, email text, email_confirmed_at timestamptz, banned_until timestamptz,
      phone text, phone_confirmed_at timestamptz, encrypted_password text, raw_user_meta_data jsonb default '{}');
    create table auth.identities (user_id uuid references auth.users(id), provider text);
    -- pg_net 흉내: 보낸 요청을 남긴다.
    create schema net;
    create table net.sent (url text, headers jsonb);
    create function net.http_post(url text, headers jsonb, body jsonb, timeout_milliseconds int) returns bigint
      language sql as $$ insert into net.sent values (url, headers); select 1::bigint $$;
  `);
  for (const file of files) {
    if (file.startsWith("0041") && devWorkerAlreadyRunning) {
      // here-dev처럼 0019가 이미 dispatch 함수를 만들어 둔 상태
      await db.exec(`create function public.dispatch_conversation_work() returns integer language sql as $$ select 0 $$;`);
    }
    await db.exec(readFileSync(new URL(file, dir), "utf8"));
  }
  return db;
}
const val = async (db: PGlite, sql: string) => (await db.query<{ v: unknown }>(sql)).rows[0]?.v;

test("0041: 처음 만드는 DB(운영)는 주소를 비워 두고, 비어 있으면 아무것도 보내지 않는다", async () => {
  const db = await database(false);
  try {
    assert.equal(await val(db, "select base_url v from public.memory_worker_config"), null);
    assert.equal(await val(db, "select public.dispatch_conversation_work() v"), 0);
    assert.equal(await val(db, "select public.dispatch_context_work() v"), 0);
    assert.equal(await val(db, "select count(*)::int v from net.sent"), 0);
    // 운영에서 기억을 켤 때 넣는 값은 받아들이고, vercel 주소가 아니면 거절한다.
    await db.exec("update public.memory_worker_config set base_url = 'https://here-prod.vercel.app'");
    await assert.rejects(db.exec("update public.memory_worker_config set base_url = 'https://evil.example.com'"));
    await assert.rejects(db.exec("insert into public.memory_worker_config(singleton) values (true)"));
  } finally { await db.close(); }
});

test("0041: 이미 작업이 돌던 DB(here-dev)는 기존 주소를 그대로 이어 쓴다", async () => {
  const db = await database(true);
  try {
    assert.equal(await val(db, "select base_url v from public.memory_worker_config"), "https://here-dev.vercel.app");
  } finally { await db.close(); }
});

test("0041: 설정 칸과 dispatch 함수는 브라우저 역할이 읽거나 부를 수 없다", async () => {
  const db = await database(false);
  try {
    for (const role of ["anon", "authenticated"]) {
      assert.equal(await val(db, `select has_table_privilege('${role}', 'public.memory_worker_config', 'select') v`), false);
      assert.equal(await val(db, `select has_function_privilege('${role}', 'public.dispatch_conversation_work()', 'execute') v`), false);
      assert.equal(await val(db, `select has_function_privilege('${role}', 'public.dispatch_context_work()', 'execute') v`), false);
    }
  } finally { await db.close(); }
});
