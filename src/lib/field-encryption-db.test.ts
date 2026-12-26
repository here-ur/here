import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync, readdirSync } from "node:fs";
import { PGlite } from "@electric-sql/pglite";
import { vector } from "@electric-sql/pglite-pgvector";
import { pgcrypto } from "@electric-sql/pglite/contrib/pgcrypto";
import { createClient } from "@supabase/supabase-js";
import { testCipher, TEST_CIPHER_ENV } from "./test-cipher.ts";
import { readLearnedPreferences, saveConversationWithPreferences } from "../features/memory/learned-preference-store.ts";
import { contextStore, createConversationContext } from "../features/memory/conversation-context.ts";
import { companionPrompt } from "../features/chat/companion-prompt.ts";

const USER = "00000000-0000-4000-8000-000000000001";
const id = (n: number) => `00000000-0000-4000-8000-${String(n).padStart(12, "0")}`;
const dir = new URL("../../supabase/migrations/", import.meta.url);
const at = () => new Date().toISOString();

// 전체 마이그레이션(크론 제외)을 올리고, 회원 한 명이 대화 저장 동의까지 한 상태를 만든다.
async function migrated() {
  const db = new PGlite({ extensions: { vector, pgcrypto } });
  await db.exec(`
    create role anon; create role authenticated; create schema auth; create schema extensions;
    create function auth.uid() returns uuid language sql stable as $$
      select nullif(current_setting('request.jwt.claim.sub',true),'')::uuid
    $$;
    grant usage on schema auth,public,extensions to authenticated,anon;
    create table auth.users (
      id uuid primary key, email text, email_confirmed_at timestamptz, banned_until timestamptz,
      phone text, phone_confirmed_at timestamptz, encrypted_password text, raw_user_meta_data jsonb default '{}'
    );
    create table auth.identities (user_id uuid references auth.users(id), provider text);
  `);
  for (const file of readdirSync(dir).filter(f => f.endsWith(".sql") && !f.includes("cron")).sort()) {
    await db.exec(readFileSync(new URL(file, dir), "utf8"));
  }
  await db.query("insert into auth.users(id) values($1)", [USER]);
  await db.query("insert into public.members(user_id) values($1)", [USER]);
  await db.exec("set role authenticated");
  await db.query("select set_config('request.jwt.claim.sub',$1,false)", [USER]);
  const consent = await db.query<{ accepted: boolean }>("select public.accept_memory_consent('2026-11-28-dev-v3',true,true) as accepted");
  assert.equal(consent.rows[0]?.accepted, true, "암호화 검증 전 현재 동의 버전을 수락한다");
  const val = async (sql: string, args: unknown[] = []) => (await db.query<{ v: unknown }>(sql, args)).rows[0]?.v;
  const save = (batch: string, messages: unknown[], fingerprint?: string) => fingerprint
    ? val("select public.save_conversation_batch($1,$2::jsonb,$3) v", [batch, JSON.stringify(messages), fingerprint])
    : val("select public.save_conversation_batch($1,$2::jsonb) v", [batch, JSON.stringify(messages)]);
  return { db, val, save };
}

test("0030: 옛 코드의 평문 저장과 새 코드의 암호문 저장이 함께 동작하고, 기록 조회는 key_version을 돌려준다", async () => {
  const { db, save } = await migrated();
  try {
    // given
    const cipher = testCipher(USER);
    const encrypted = cipher.encryptBatch([{ id: id(11), role: "user", content: "오늘 좀 지쳤어", at: at() }]);
    // when
    assert.equal(await save(id(1), [{ id: id(10), role: "user", content: "평문", at: at() }]), true);
    assert.equal(await save(id(2), encrypted.messages, encrypted.fingerprint), true);
    // then
    const rows = (await db.query<{ content: string; content_key_version: number }>("select * from public.list_conversation_messages()")).rows;
    const stored = rows.find(r => r.content_key_version === 1)!;
    assert.equal(rows.find(r => r.content_key_version === 0)?.content, "평문");
    assert.doesNotMatch(stored.content, /지쳤어/);
    assert.equal(cipher.decryptContent(stored.content, 1), "오늘 좀 지쳤어");
  } finally { await db.close(); }
});

test("0030: 암호문이 매번 달라도 같은 배치·메시지의 재전송은 중복 없이 성공하고, 내용이 다르면 충돌로 거절한다", async () => {
  const { db, val, save } = await migrated();
  try {
    // given
    const cipher = testCipher(USER);
    const plain = [{ id: id(20), role: "user", content: "기타 배우고 있어", at: at() }];
    const first = cipher.encryptBatch(plain);
    const replay = cipher.encryptBatch(plain);
    assert.notEqual(first.messages[0].content, replay.messages[0].content);
    await save(id(3), first.messages, first.fingerprint);
    // when / then
    assert.equal(await save(id(3), replay.messages, replay.fingerprint), true, "same batch replay");
    assert.equal(await save(id(4), replay.messages, replay.fingerprint), true, "same message in another batch (outbox)");
    assert.equal(await val("select count(*)::int v from public.conversation_messages"), 1);
    const changed = cipher.encryptBatch([{ ...plain[0], content: "기타 그만뒀어" }]);
    await assert.rejects(save(id(3), changed.messages, changed.fingerprint), /batch_conflict/);
    await assert.rejects(save(id(5), changed.messages, changed.fingerprint), /message_conflict/);
  } finally { await db.close(); }
});

test("0030: 0030 이전에 md5 지문·해시 없이 저장된 데이터는 새 코드가 다시 보내도 충돌로 보지 않는다", async () => {
  const { db, val, save } = await migrated();
  try {
    // given: saved by the old code (md5 fingerprint, plaintext, no hash)
    const plain = [{ id: id(30), role: "user", content: "옛 대화", at: at() }];
    await save(id(6), plain);
    // when: the new code replays it encrypted with an HMAC fingerprint
    const replay = testCipher(USER).encryptBatch(plain);
    // then
    assert.equal(await save(id(6), replay.messages, replay.fingerprint), true);
    assert.equal(await save(id(7), replay.messages, replay.fingerprint), true);
    assert.equal(await val("select content v from public.conversation_messages where id=$1", [id(30)]), "옛 대화", "never overwritten");
  } finally { await db.close(); }
});

test("0030: 해시 없는 암호문과 평문 한도를 넘는 글은 DB가 거절한다", async () => {
  const { db, save } = await migrated();
  try {
    // given
    const [message] = testCipher(USER).encryptBatch([{ id: id(40), role: "user", content: "안녕", at: at() }]).messages;
    // when / then
    await assert.rejects(save(id(8), [{ ...message, hash: undefined }], "a".repeat(64)), /invalid_message/);
    await assert.rejects(save(id(9), [{ id: id(41), role: "user", content: "가".repeat(8001), at: at() }]), /invalid_message/);
  } finally { await db.close(); }
});

test("0030: 기억 요약은 key_version과 함께 저장되고 검색·누적 요약 조회가 버전을 돌려준다", async () => {
  const { db, val } = await migrated();
  try {
    // given
    const cipher = testCipher(USER);
    const summary = cipher.encryptSummary("conversation_memories", "사용자는 기타를 배우고 있다고 말했다.");
    const job = await val("select public.claim_memory($1) v", ["f".repeat(64)]) as { id: string; lease: string };
    const embedding = JSON.stringify([1, ...Array(1535).fill(0)]);
    // when
    const saved = await val("select public.finish_memory($1,$2,$3,$4::extensions.vector,'m','memory-v1',$5::smallint) v",
      [job.id, job.lease, summary.value, embedding, summary.keyVersion]);
    // then
    assert.equal(saved, true);
    const [hit] = (await db.query<{ summary: string; summary_key_version: number }>(
      "select * from public.match_memories($1::extensions.vector,'text-embedding-3-large')", [embedding])).rows;
    assert.equal(hit.summary_key_version, 1);
    assert.equal(cipher.decryptSummary("conversation_memories", hit.summary, 1), "사용자는 기타를 배우고 있다고 말했다.");
    assert.deepEqual((await db.query("select * from public.read_chat_summary()")).rows, []);
  } finally { await db.close(); }
});

test("0030: 다시 만든 함수의 실행 권한은 이전과 같다", async () => {
  const { db } = await migrated();
  try {
    // given
    await db.exec("reset role; set role anon");
    // when / then
    await assert.rejects(db.query("select public.save_conversation_batch($1,'[]'::jsonb)", [id(1)]), /permission denied/);
    await assert.rejects(db.query("select * from public.list_conversation_messages()"), /permission denied/);
    assert.equal((await db.query<{ v: boolean }>("select public.finish_context_work('x','',  '[]'::jsonb, '{}'::uuid[], 'm') v")).rows[0].v, false);
    assert.equal((await db.query<{ v: boolean }>("select public.finish_conversation_work('x', null, null, null) v")).rows[0].v, false);
  } finally { await db.close(); }
});

// Run the normal Supabase client against the actual migrated SQL functions, entirely in memory.
function preferenceClient(db: PGlite) {
  return createClient('http://localhost', 'local-test', {
    auth: { persistSession: false, autoRefreshToken: false },
    global: { fetch: async (url, init) => {
      const name = String(url).split('/rpc/').pop();
      const args = JSON.parse(String(init?.body ?? '{}'));
      if (name === 'read_conversation_preferences') {
        const res = await db.query('select * from public.read_conversation_preferences($1::jsonb)',[JSON.stringify(args.p_pending ?? [])]);
        return Response.json(res.rows);
      }
      if (name === 'read_chat_summary') return Response.json((await db.query('select * from public.read_chat_summary()')).rows);
      if (name === 'context_access_revision') {
        const row = await db.query<{revision:number}>('select public.context_access_revision() as revision');
        return Response.json(row.rows[0].revision);
      }
      assert.ok(name === 'save_conversation_with_preferences' || name === 'save_conversation_batch');
      const params = [args.p_id, JSON.stringify(args.p_messages), args.p_fingerprint];
      let signature = '$1,$2::jsonb,$3';
      if (name === 'save_conversation_with_preferences') {
        params.push(JSON.stringify(args.p_changes));
        signature += ',$4::jsonb';
      }
      const res = await db.query<{saved: boolean}>(`select public.${name}(${signature}) as saved`, params);
      return Response.json(res.rows[0].saved);
    }},
  });
}

test('대화 선호를 암호화해 저장하고 다른 세션에서 다시 읽어 실제 대화 지시에 반영한다', async t => {
  const {db, val} = await migrated();
  t.after(() => db.close());
  for (const [key, value] of Object.entries(TEST_CIPHER_ENV)) {
    const previous = process.env[key];
    process.env[key] = value;
    t.after(() => { if (previous === undefined) delete process.env[key]; else process.env[key] = previous; });
  }
  const cipher = testCipher(USER);
  const first = {userId: USER, supabase: preferenceClient(db)};
  const fresh = () => ({userId: USER, supabase: preferenceClient(db)});
  const read = () => readLearnedPreferences(fresh(), AbortSignal.timeout(5000));
  // Midday KST on past dates, independent of the time the test runs.
  const day = 86400000;
  const midnight = Math.floor((Date.now() + 9 * 3600000) / day) * day - 9 * 3600000;
  const atDay = (ago: number, minute = 0) => midnight - day * ago + (12 * 60 + minute) * 60000;
  const write = async (n: number, text: string, at: number, role = 'user') => {
    const result = await saveConversationWithPreferences(first,id(1000+n),[{id:id(n),role,content:text,at}],cipher);
    assert.equal(result.error,null,result.error?.message);
    assert.equal(result.data,true);
  };
  // Reconnect without replaying the conversation. A delayed grant cannot undo a newer refusal.
  await write(90, '존댓말로 해 주세요. 이름 부르지 마세요. 농담하지 마세요.', atDay(10));
  await write(91, '우리 말 놓자. 이름 불러도 돼. 농담해도 돼.', atDay(11));
  await write(92, '말 놔도 돼.', atDay(9), 'assistant');
  assert.deepEqual(await read(), {speech:'polite',address:'omit',humor:'off'});
  const greeting = await createConversationContext(contextStore(fresh(),cipher), {summaryKey:''})(
    [{role:'user',content:'안녕'}], AbortSignal.timeout(5000), [{id:id(93),at:atDay(9),content:'말 놓자'}]);
  assert.deepEqual(greeting.learned_preferences, {speech:'casual',address:'omit',humor:'off'});
  await write(94, '대화 방식 선호 지워줘.', atDay(8));
  assert.deepEqual(await read(), {});
  const listened = '내 얘기를 먼저 들어주니까 편했어.';
  const advice = '구체적으로 방법을 알려줘서 도움이 됐어.';
  const explicit = '앞으로는 먼저 방법 하나를 제안해 줘.';
  await write(101, listened, atDay(7));
  await Promise.all([write(101, listened, atDay(7)), write(102, listened, atDay(7,2))]);
  await write(103, listened, atDay(6), 'assistant');
  await write(104, '응', atDay(6));
  assert.deepEqual(await read(), {});
  await write(105, listened, atDay(6,2));
  assert.deepEqual(await read(), {support:'listen_first'});
  const nextContext = createConversationContext(contextStore(fresh(), cipher), {summaryKey:''});
  const context = await nextContext([{role:'user',content:'오늘 회의에서 말하다 막혔어.'}], AbortSignal.timeout(5000));
  assert.deepEqual(context.learned_preferences, {support:'listen_first'});
  assert.match(companionPrompt({},context), /"learned_preferences":\{"support":"listen_first"\}/);
  assert.equal(await val("select count(*)::int v from public.conversation_preferences where encrypted_value ~ 'listen_first|들어줘'"),0);

  // Corrections within a day use source time, even if the older message arrives last.
  await write(106, advice, atDay(6,4));
  await write(107, listened, atDay(6,3));
  assert.deepEqual(await read(), {});
  await write(108, advice, atDay(5));
  assert.deepEqual(await read(), {support:'advice_welcome'});

  await write(109, '평소에는 해결책부터 말해 주는 것보다 내 얘기를 먼저 들어주는 게 좋아.', atDay(5,1));
  await write(110, advice, atDay(4));
  await write(111, advice, atDay(3));
  assert.deepEqual(await read(), {support:'listen_first'});
  await write(112, '조언에 대한 선호는 잊어줘.', atDay(2));
  await write(113, explicit, atDay(4,3));
  await write(109, '평소에는 해결책부터 말해 주는 것보다 내 얘기를 먼저 들어주는 게 좋아.', atDay(5,1));
  assert.deepEqual(await read(), {});
  await write(114, listened, atDay(2,1));
  assert.deepEqual(await read(), {});
  await write(115, listened, atDay(1));
  assert.deepEqual(await read(), {support:'listen_first'});

  await write(116, '앞으로는 내가 부탁할 때만 추천해 줘.', atDay(1,1));
  assert.deepEqual(await read(), {support:'listen_first',suggestions:'on_request'});
  const pendingRead = (n: number, content: string, at: number) => readLearnedPreferences(fresh(), undefined, [{id:id(n),content,at}]);
  assert.deepEqual(await pendingRead(118,'앞으로는 먼저 추천해 줘.',atDay(1,2)), {support:'listen_first',suggestions:'welcome'});
  assert.deepEqual(await pendingRead(119,'추천에 대한 선호는 잊어줘.',atDay(1,2)), {support:'listen_first'});
  assert.deepEqual(await pendingRead(118,'앞으로는 먼저 추천해 줘.',atDay(2,2)), {support:'listen_first',suggestions:'on_request'});
  assert.deepEqual(await read(), {support:'listen_first',suggestions:'on_request'});
  await db.exec('reset role');
  // Move raw turns outside the retention window and run the existing retention job.
  await db.exec("update public.conversation_messages set created_at = now() - interval '31 days'; select public.purge_expired_conversations()");
  await db.exec('set role authenticated');
  assert.deepEqual(await read(), {suggestions:'on_request'});
  assert.equal(await val('select count(*)::int v from public.conversation_preferences where feedback_source_id is not null'),0);

  // The durable preference can still be forgotten after raw transcript expiration.
  await db.exec('reset role');
  await db.query("insert into public.conversation_memories(id,user_id,source_key) values($1,$2,encode(sha256(convert_to('conversation:' || $3,'UTF8')),'hex'))",[id(400),USER,id(1116)]);
  await db.query("insert into public.conversation_memories(id,user_id,source_key) values($1,$2,repeat('b',64))",[id(401),USER]);
  // The worker marks the contributor deleted while merging. A standing preference survives this;
  // the user's subsequent forget on the visible target must also forget its merged sources.
  await db.query("insert into public.memory_merge_sources(source_id,target_id) values($1,$2)",[id(400),id(401)]);
  await db.query("update public.conversation_memories set status='deleted' where id=$1",[id(400)]);
  await db.exec('set role authenticated');
  assert.deepEqual(await read(), {suggestions:'on_request'});
  const beforeForget = Number(await val('select public.context_access_revision() v'));
  assert.equal(await val('select public.forget_memory($1) v',[id(401)]),true);
  assert.equal(await val('select public.context_access_revision() v'),beforeForget+1);
  assert.deepEqual(await read(), {});
  assert.deepEqual(await pendingRead(116,'앞으로는 내가 부탁할 때만 추천해 줘.',atDay(1,1)), {});
  await write(116, '앞으로는 내가 부탁할 때만 추천해 줘.', atDay(1,1));
  assert.deepEqual(await read(), {});

  await write(117, '앞으로는 내가 부탁할 때만 추천해 줘.', Date.now() - 1000);
  assert.deepEqual(await read(), {suggestions:'on_request'});
  await db.exec('reset role');
  await db.query('insert into auth.users(id) values($1)',[id(99)]);
  await db.query('insert into public.members(user_id) values($1)',[id(99)]);
  await db.exec('set role authenticated');
  await db.query("select set_config('request.jwt.claim.sub',$1,false)",[id(99)]);
  assert.equal(await val("select public.accept_memory_consent('2026-11-28-dev-v3',true,true) v"),true);
  const other = {userId:id(99),supabase:preferenceClient(db)};
  assert.deepEqual(await readLearnedPreferences(other),{});
  const boundary = midnight - 3 * day;
  const otherMessage = (n: number, at: number) => saveConversationWithPreferences(other,id(n+1000),[
    {id:id(n),role:'user',content:listened,at},
  ],testCipher(other.userId));
  assert.equal((await otherMessage(501,boundary - 1)).data,true);
  assert.equal((await otherMessage(502,boundary + 1)).data,true);
  assert.deepEqual(await readLearnedPreferences(other),{support:'listen_first'});
  await db.query("select set_config('request.jwt.claim.sub',$1,false)",[USER]);
  assert.deepEqual(await read(),{suggestions:'on_request'});
  await db.exec('select public.withdraw_memory_consent()');
  assert.deepEqual(await read(), {});
  assert.deepEqual(await pendingRead(118,'앞으로는 먼저 추천해 줘.',atDay(1,2)), {});
  await db.exec("select public.accept_memory_consent('2026-11-28-dev-v3',true,true)");
  assert.deepEqual(await pendingRead(118,'앞으로는 먼저 추천해 줘.',atDay(1,2)), {});
  await write(116, '앞으로는 내가 부탁할 때만 추천해 줘.', atDay(1,1));
  assert.deepEqual(await read(), {});
});

test('선호의 근거가 작성자 메시지가 아니면 같은 트랜잭션의 대화 저장도 취소된다', async () => {
  const {db,val} = await migrated();
  try {
    const cipher = testCipher(USER);
    const message = {id:id(201),role:'assistant',content:'앞으로는 내가 부탁할 때만 추천해 줘.',at:at()};
    const {messages, fingerprint} = cipher.encryptBatch([message]);
    const change = {preference:'suggestions',kind:'explicit',source_id:message.id,encrypted_value:messages[0].content,key_version:1};
    await assert.rejects(val('select public.save_conversation_with_preferences($1,$2::jsonb,$3,$4::jsonb) v',
      [id(2000),JSON.stringify(messages),fingerprint,JSON.stringify([change])]),/invalid_preference_source/);
    assert.equal(await val('select count(*)::int v from public.conversation_messages'),0);
    assert.equal(await val('select count(*)::int v from public.conversation_preferences'),0);
    assert.equal(await val("select has_table_privilege('authenticated','public.conversation_preferences','UPDATE') v"),false);
  } finally { await db.close(); }
});

test('해시 없는 레거시 발화의 재전송은 선호 생성을 건너뛰고 같은 배치의 새 답변은 저장한다', async () => {
  const {db,val,save} = await migrated();
  try {
    const legacy = {id:id(301),role:'user',content:'앞으로는 내가 부탁할 때만 추천해 줘.',at:at()};
    await save(id(3000),[legacy]);
    const res = await saveConversationWithPreferences({userId:USER,supabase:preferenceClient(db)},id(3001),[
      {...legacy,content:'앞으로는 먼저 추천해 줘.'},
      {id:id(302),role:'assistant',content:'알겠어.',at:at()},
    ],testCipher(USER));
    assert.equal(res.error,null);
    assert.equal(res.data,true);
    assert.equal(await val('select count(*)::int v from public.conversation_messages'),2);
    assert.equal(await val('select count(*)::int v from public.conversation_preferences'),0);
  } finally { await db.close(); }
});

test('서로 다른 두 선호의 저장·망각은 배치당 한 번만 맥락 버전을 올리고, 재전송·늦은 입력은 그대로 둔다', async () => {
  const {db,val} = await migrated();
  try {
    const member = {userId:USER,supabase:preferenceClient(db)};
    const cipher = testCipher(USER);
    const base = Date.now()-120000;
    const both = [
      {id:id(701),role:'user',at:base,content:'평소에는 해결책부터 말해 주는 것보다 내 얘기를 먼저 들어주는 게 좋아.'},
      {id:id(702),role:'user',at:base+1000,content:'앞으로는 내가 부탁할 때만 추천해 줘.'},
    ];
    const revision = () => val('select public.context_access_revision() v');
    const write = async (batch: number, messages: typeof both) => {
      const result = await saveConversationWithPreferences(member,id(batch),messages,cipher);
      assert.equal(result.error,null);
      assert.equal(result.data,true);
    };
    assert.equal(await revision(),0);
    await write(710,both);
    assert.equal(await revision(),1);
    assert.equal(await val('select count(*)::int v from public.conversation_preferences'),2);
    await write(710,both);
    await write(711,[{...both[1],id:id(703),at:base-1000}]);
    await write(712,[{...both[1],id:id(704),at:base+2000,content:'응'}]);
    assert.equal(await revision(),1);

    const summary = cipher.encryptSummary('chat_context_state','이미 저장된 대화 요약');
    await db.exec('reset role');
    await db.query('update public.chat_context_state set summary=$1,summary_key_version=$2 where user_id=$3',[summary.value,summary.keyVersion,USER]);
    await db.exec('set role authenticated');
    const forget = [{id:id(705),role:'user',at:base+3000,content:'그 대화 방식 선호는 잊어줘.'}];
    await write(713,forget);
    assert.equal(await revision(),2);
    await write(713,forget);
    assert.equal(await revision(),2);
    const stored = (await db.query<{summary:string;summary_key_version:number}>('select * from public.read_chat_summary()')).rows[0];
    assert.equal(cipher.decryptSummary('chat_context_state',stored.summary,stored.summary_key_version),'이미 저장된 대화 요약');
  } finally { await db.close(); }
});

test('구버전 DB가 새 선호를 거절하면 암호문과 기존 선호만 재전송하고 동의 오류는 그대로 둔다', async () => {
  for (const error of ['invalid_preference', 'consent_required', 'invalid_preference_source', 'missing_rpc', 'internal_function_missing']) {
    const requests: {p_messages: unknown; p_changes: {preference:string}[]}[] = [];
    const supabase = createClient('http://localhost', 'local-test', {
      auth: {persistSession:false, autoRefreshToken:false},
      global: {fetch:async (_url,init) => {
        requests.push(JSON.parse(String(init?.body)));
        const code = error === 'missing_rpc' ? 'PGRST202' : error === 'internal_function_missing' ? '42883' : 'P0001';
        return requests.length === 1 ? Response.json({code,message:error},{status:400}) : Response.json(true);
      }},
    });
    const result = await saveConversationWithPreferences({userId:USER,supabase},id(701),[
      {id:id(702),role:'user',at:at(),content:'앞으로 먼저 추천해 줘. 이름으로 부르지 마.'},
    ],testCipher(USER));
    assert.deepEqual(requests[0].p_changes.map(c=>c.preference), ['suggestions','address']);
    assert.doesNotMatch(JSON.stringify(requests),/추천해|부르지|omit|welcome/);
    if (error === 'missing_rpc') {
      assert.equal(result.data,true);
      assert.equal(requests.length,2);
      assert.deepEqual({...requests[1],p_changes:requests[0].p_changes},requests[0]);
      assert.equal('p_changes' in requests[1],false);
    } else if (error === 'invalid_preference') {
      assert.equal(result.data,true);
      assert.deepEqual(requests[1].p_messages,requests[0].p_messages);
      assert.deepEqual(requests[1].p_changes,[requests[0].p_changes[0]]);
    } else {
      assert.equal(requests.length,1);
      assert.equal(result.error?.message,error);
    }
  }
});
