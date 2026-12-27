import assert from "node:assert/strict";
import test from "node:test";
import { signedIn, withFakeApi } from "../../lib/fake-api.ts";
import { checkEntry, type Entry } from "./session-entry.ts";

const userId = "member-a";
const MEMBER = { body: { status: "member", withdrawalDeadline: null, basicsNeeded: false } };
const NOT_REGISTERED = { body: { status: "not_registered", withdrawalDeadline: null, basicsNeeded: false } };
type Reply = { status?: number; body?: unknown };
/** 로그인은 auth로, 서버의 회원 확인(GET)·가입(POST)은 member·register로 답한다. */
async function enter({ auth = {}, member = MEMBER as Reply, register = { status: 500 } as Reply, timeoutMs }: {
  auth?: object; member?: Reply; register?: Reply; timeoutMs?: number;
} = {}) {
  let entry: Entry | undefined;
  const calls = await withFakeApi(call => {
    assert.equal(call.path, "/api/member");
    return call.method === "POST" ? register : member;
  }, async () => { entry = await checkEntry(signedIn(userId, auth), timeoutMs); });
  return { entry, registrations: calls.filter(call => call.method === "POST").length };
}
const entryOf = async (options?: Parameters<typeof enter>[0]) => (await enter(options)).entry;

test("기존 회원은 가입을 되풀이하지 않고 입장한다", async () => {
  assert.deepEqual(await enter(), { entry: { kind: "member", id: userId }, registrations: 0 });
});
test("회원 조회 장애는 로그인·가입으로 가지 않고 다시 확인한다", async () => {
  assert.deepEqual(await enter({ member: { status: 503, body: { error: "잠시 뒤" } } }), { entry: { kind: "retry" }, registrations: 0 });
  assert.deepEqual(await entryOf({ member: { body: {} } }), { kind: "retry" }, "모르는 응답으로 가입시키지 않는다");
});
test("로그인하지 않았을 때만 로그인 화면으로, 장애와 시간 초과는 다시 확인한다", async () => {
  const session = (error: Error | null) => ({ getSession: async () => ({ data: { session: null }, error }) });
  assert.deepEqual(await entryOf({ auth: session(null) }), { kind: "login" });
  assert.deepEqual(await entryOf({ auth: session(Error("login_unavailable")) }), { kind: "retry" });
  assert.deepEqual(await entryOf({ auth: { getSession: () => new Promise(() => {}) }, timeoutMs: 5 }), { kind: "retry" });
});
test("처음 온 사람은 서버가 회원으로 등록한 뒤에만 입장한다", async () => {
  assert.deepEqual(await enter({ member: NOT_REGISTERED, register: { body: { registered: true } } }), { entry: { kind: "member", id: userId }, registrations: 1 });
  for (const register of [{ body: { registered: false } }, { status: 503, body: { error: "잠시 뒤" } }]) {
    assert.deepEqual(await entryOf({ member: NOT_REGISTERED, register }), { kind: "retry" });
  }
});
test("탈퇴한 계정은 들이지 않고, 7일 안이면 취소할지 묻는다", async () => {
  const pending = { body: { status: "withdrawal_pending", withdrawalDeadline: "2026-11-27T00:00:00Z", basicsNeeded: false } };
  assert.deepEqual(await entryOf({ member: pending }), { kind: "withdrawal-pending", id: userId, until: "2026-11-27T00:00:00.000Z" });
  assert.deepEqual(await entryOf({ member: { body: { status: "withdrawn", withdrawalDeadline: null, basicsNeeded: false } } }), { kind: "withdrawn" });
});
