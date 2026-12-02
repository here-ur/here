import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { PGlite } from "@electric-sql/pglite";
import { parseQuotaStatus, quotaSummary } from "./quota-status.ts";

const status = (chatUsed: number, voiceUsed: number) => ({ chat: { limit: 200, used: chatUsed }, realtime: { limit: 60, used: voiceUsed }, resetAt: 1_800_000_000 });

test("남은 대화량 응답은 모양이 맞을 때만 읽고, 아니면 감춘다", () => {
  const raw = { chat: { limit: 200, used: 12 }, realtime: { limit: 60, used: 3 }, reset_at: 1_800_000_000 };
  assert.deepEqual(parseQuotaStatus(raw), status(12, 3));
  for (const bad of [null, "x", {}, { ...raw, chat: { limit: 0, used: 0 } }, { ...raw, realtime: { limit: 60, used: -1 } }, { ...raw, reset_at: "soon" }]) {
    assert.equal(parseQuotaStatus(bad), null);
  }
});

test("막대와 부족 상태는 표시된 글 대화 잔여량 기준이며 음성 잔여량과 독립적이다", () => {
  assert.deepEqual(quotaSummary(status(20, 6)), { chatLeft: 180, voiceLeft: 54, ratio: 0.9, state: "ok" });
  assert.deepEqual(quotaSummary(status(10, 35)), { chatLeft: 190, voiceLeft: 25, ratio: 0.95, state: "ok" });
  assert.deepEqual(quotaSummary(status(0, 60)), { chatLeft: 200, voiceLeft: 0, ratio: 1, state: "ok" });
  assert.equal(quotaSummary(status(170, 0)).state, "low");
  assert.equal(quotaSummary(status(160, 0)).state, "ok");
  assert.equal(quotaSummary(status(200, 10)).state, "out");
  assert.deepEqual(quotaSummary(status(230, 60)), { chatLeft: 0, voiceLeft: 0, ratio: 0, state: "out" });
});

test('40회 상품 한도는 생성 중 예약도 반영하고 잘못된 예약 값은 숨긴다', () => {
  const raw = { chat: { limit: 40, used: 38, reserved: 1 }, realtime: { limit: 60, used: 0 }, reset_at: 1_800_000_000 };
  const parsed = parseQuotaStatus(raw);
  assert.ok(parsed);
  assert.equal(quotaSummary(parsed).chatLeft, 1);
  assert.equal(parseQuotaStatus({ ...raw, chat: { ...raw.chat, reserved: -1 } }), null);
});

test("PostgreSQL: 본인 하루 사용량만 읽고, 읽어도 한도를 쓰지 않으며, 한도 값은 소비와 같다", async () => {
  const db = new PGlite();
  const a = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", b = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb";
  const asUser = async (id: string) => { await db.exec("reset role; set role authenticated"); await db.query("select set_config('request.jwt.claim.sub',$1,false)", [id]); };
  type Row = { chat: { limit: number; used: number }; realtime: { limit: number; used: number }; reset_at: number } | null;
  const read = async () => (await db.query<{ s: Row }>("select public.api_quota_status() as s")).rows[0].s;
  try {
    await db.exec(`create role anon; create role authenticated; create schema auth;
      create function auth.uid() returns uuid language sql stable as $$ select nullif(current_setting('request.jwt.claim.sub',true),'')::uuid $$;
      grant usage on schema auth,public to authenticated,anon;
      create table public.members(user_id uuid primary key); insert into public.members values('${a}'),('${b}');`);
    for (const file of ["0004_api_limits.sql", "0006_api_quota_status.sql"]) {
      await db.exec(readFileSync(new URL(`../../supabase/migrations/${file}`, import.meta.url), "utf8"));
    }
    await asUser(a);
    const before = await read();
    assert.deepEqual([before?.chat, before?.realtime], [{ limit: 200, used: 0 }, { limit: 60, used: 0 }]);
    assert.equal(before!.reset_at % 86400, 0);
    for (let i = 0; i < 3; i++) await db.query("select public.consume_api_quota('chat')");
    await db.query("select public.consume_api_quota('realtime')");
    await read(); await read();
    const after = await read();
    assert.deepEqual([after?.chat.used, after?.realtime.used], [3, 1]);
    // 소비 쪽 한도도 같은 함수에서 온다: 하루 200번을 채우면 거절된다.
    await db.exec("reset role");
    await db.query("update public.api_usage_windows set used=200 where user_id=$1 and resource='chat' and window_seconds=86400", [a]);
    await asUser(a);
    assert.equal((await db.query<{ q: { allowed: boolean } }>("select public.consume_api_quota('chat') as q")).rows[0].q.allowed, false);
    assert.equal((await read())?.chat.used, 200);
    await asUser(b); assert.equal((await read())?.chat.used, 0);
    await asUser(""); assert.equal(await read(), null);
    await assert.rejects(db.query("select public.api_quota_limits('chat')"), /permission denied/);
    await db.exec("reset role; set role anon");
    await assert.rejects(read(), /permission denied/);
  } finally { await db.close(); }
});

test('음성 시간은 초 단위의 일·월 구간을 검증하고 남은 시간을 내림 표시한다', async () => {
 const {parseVoiceUsage,voiceTimeLeft}=await import('./quota-status.ts');
 const usage={call_limit_seconds:300,active_call:false,day:{limit_seconds:600,used_seconds:59.2,reset_at:1800000000},month:{limit_seconds:1800,used_seconds:1801,reset_at:1800000000}};
 assert.ok(parseVoiceUsage(usage));assert.equal(voiceTimeLeft(usage.day),'9분 0초');assert.equal(voiceTimeLeft(usage.month),'0분 0초');
 assert.equal(parseVoiceUsage({...usage,day:{...usage.day,used_seconds:NaN}}),null);
 assert.equal(parseVoiceUsage({...usage,month:{...usage.month,used_seconds:-1}}),null);
});

test("메뉴의 음성 시간은 오늘·이번 달 중 적은 쪽을 짧게 적는다", async () => {
  const { voiceLeft, voiceShort } = await import("./quota-status.ts");
  assert.deepEqual([396, 60, 59.9, 1, 0, -5].map(voiceShort), ["6분", "1분", "59초", "1초", "0분", "0분"]);
  const usage = (day: number, month: number) => ({ call_limit_seconds: 300, active_call: false, day: { limit_seconds: 600, used_seconds: day, reset_at: 1_800_000_000 }, month: { limit_seconds: 1800, used_seconds: month, reset_at: 1_800_000_000 } });
  assert.deepEqual(voiceLeft(usage(204, 780)), { seconds: 396, monthSeconds: 1020, ratio: 0.66, state: "ok", byMonth: false });
  assert.deepEqual(voiceLeft(usage(510, 780)), { seconds: 90, monthSeconds: 1020, ratio: 0.15, state: "low", byMonth: false });
  // 오늘은 10분이 남았어도 이번 달이 2분뿐이면 2분만 쓸 수 있다.
  assert.deepEqual(voiceLeft(usage(0, 1680)), { seconds: 120, monthSeconds: 120, ratio: 0.2, state: "ok", byMonth: true });
  assert.equal(voiceLeft(usage(600, 780)).state, "out");
  assert.equal(voiceLeft(usage(0, 1800.4)).state, "out");
});

test("메뉴의 막대 하나는 글과 음성의 남은 비율을 평균하고, 둘 다 다 썼을 때만 0%다", async () => {
  const { quotaTotal } = await import("./quota-status.ts");
  const voice = (day: number, month = 0) => ({ call_limit_seconds: 300, active_call: false, day: { limit_seconds: 600, used_seconds: day, reset_at: 1_800_000_000 }, month: { limit_seconds: 1800, used_seconds: month, reset_at: 1_800_000_000 } });
  const of = (chatUsed: number, v?: ReturnType<typeof voice>) => quotaTotal({ chat: { limit: 40, used: chatUsed }, realtime: { limit: 60, used: 0 }, resetAt: 1_800_000_000, ...(v ? { voice: v } : {}) });
  assert.deepEqual(of(0, voice(0)), { ratio: 1, percent: 100, state: "ok" });
  assert.deepEqual(of(10, voice(300)), { ratio: 0.625, percent: 63, state: "ok" });
  // 음성을 다 써도 글이 남아 있으면 0%가 아니다. 반대도 같다.
  assert.equal(of(0, voice(600)).percent, 50);
  assert.equal(of(40, voice(0)).percent, 50);
  assert.deepEqual(of(40, voice(600)), { ratio: 0, percent: 0, state: "out" });
  // 이번 달 음성 한도가 먼저 닳으면 그만큼만 남은 것으로 센다.
  assert.equal(of(0, voice(0, 1800)).percent, 50);
  // 조금이라도 남았으면 1%, 조금이라도 썼으면 99%로 적는다.
  assert.equal(of(40, voice(599)).percent, 1);
  assert.equal(of(0, voice(1)).percent, 99);
  assert.equal(of(36, voice(540)).state, "low");
  // 음성 정보가 없는 서버에서는 글 대화만으로 계산한다.
  assert.deepEqual(of(10), { ratio: 0.75, percent: 75, state: "ok" });
});
