import test from "node:test";
import assert from "node:assert/strict";
import { createLoginClient, type LoginEvent, type TabChannel } from "./login-session.ts";

type Reply = { status?: number; body?: unknown } | Error;
const tokenOf = (userId: string) => `header.${Buffer.from(JSON.stringify({ sub: userId })).toString("base64url")}.signature`;
const renewed = (userId: string): Reply => ({ body: { accessToken: tokenOf(userId), expiresInSeconds: 3600 } });

/** 서버가 replies를 차례로 답하는 동안 task를 돌린다. 부른 주소를 돌려준다. */
async function withServer(replies: Reply[], task: () => Promise<void>): Promise<string[]> {
  const calls: string[] = [];
  const previous = globalThis.fetch;
  globalThis.fetch = (async (input: string, init: RequestInit) => {
    assert.equal(init.credentials, "include");
    calls.push(input);
    const reply = replies.shift();
    if (!reply) throw Error("unexpected_request");
    if (reply instanceof Error) throw reply;
    return new Response(reply.body === undefined ? null : JSON.stringify(reply.body), { status: reply.status ?? 200 });
  }) as typeof fetch;
  try { await task(); } finally { globalThis.fetch = previous; }
  return calls;
}
/** 같은 브라우저의 탭들 */
function tabs(count: number): TabChannel[] {
  const channels: TabChannel[] = Array.from({ length: count }, () => ({ onmessage: null, postMessage() {} }));
  for (const channel of channels) channel.postMessage = data => {
    for (const other of channels) if (other !== channel) other.onmessage?.({ data } as MessageEvent);
  };
  return channels;
}
const settled = () => new Promise(resolve => setTimeout(resolve, 0));

test("동시에 토큰을 찾아도 갱신은 한 번만 하고, 받은 토큰을 다시 쓴다", async () => {
  const { auth } = createLoginClient();
  const calls = await withServer([renewed("a")], async () => {
    const [first, second] = await Promise.all([auth.getSession(), auth.getSession()]);
    assert.equal(first.data.session?.user.id, "a");
    assert.equal(second.data.session?.access_token, tokenOf("a"));
    await auth.getSession();
  });
  assert.deepEqual(calls, ["/api/auth/refresh"]);
});
test("만료까지 10분이 안 남으면 새 토큰을 받는다", async () => {
  let now = 0;
  const { auth } = createLoginClient({ now: () => now });
  const calls = await withServer([renewed("a"), renewed("a")], async () => {
    await auth.getSession();
    now = 51 * 60_000;
    await auth.getSession();
  });
  assert.equal(calls.length, 2);
});
test("로그인하지 않은 것과 서버에 닿지 못한 것을 구분한다", async () => {
  await withServer([{ status: 401 }, { status: 503 }, Error("offline")], async () => {
    assert.deepEqual(await createLoginClient().auth.getSession(), { data: { session: null }, error: null });
    for (const { auth } of [createLoginClient(), createLoginClient()]) {
      const { data, error } = await auth.getSession();
      assert.equal(data.session, null);
      assert.ok(error);
    }
  });
});
test("서버가 잠깐 멈춰도 만료 전 토큰은 계속 쓴다", async () => {
  let now = 0;
  const { auth } = createLoginClient({ now: () => now });
  await withServer([renewed("a"), { status: 503 }, { status: 503 }], async () => {
    await auth.getSession();
    now = 55 * 60_000;
    assert.equal((await auth.getSession()).data.session?.user.id, "a");
    now = 61 * 60_000;
    assert.ok((await auth.getSession()).error);
  });
});
test("쓰던 중에 서버가 세션을 끊었으면 로그아웃을 알린다", async () => {
  let now = 0;
  const events: LoginEvent[] = [];
  const { auth } = createLoginClient({ now: () => now });
  auth.onAuthStateChange(event => events.push(event));
  await withServer([renewed("a"), { status: 401 }], async () => {
    await auth.getSession();
    now = 55 * 60_000;
    assert.equal((await auth.getSession()).data.session, null);
  });
  assert.deepEqual(events, ["SIGNED_OUT"]);
});
test("로그아웃하면 다른 탭도 로그아웃된다", async () => {
  const [here, there] = tabs(2).map(channel => createLoginClient({ channel }));
  const events: LoginEvent[] = [];
  there.auth.onAuthStateChange(event => events.push(event));
  const calls = await withServer([renewed("a"), renewed("a"), { status: 204 }], async () => {
    await there.auth.getSession();
    await here.auth.getSession();
    assert.deepEqual(await here.auth.signOut(), { error: null });
  });
  assert.equal(calls.at(-1), "/api/auth/logout");
  assert.deepEqual(events, ["SIGNED_OUT"]);
});
test("로그아웃하지 못했으면 로그인한 상태를 그대로 둔다", async () => {
  const { auth } = createLoginClient();
  await withServer([renewed("a"), Error("offline")], async () => {
    await auth.getSession();
    assert.ok((await auth.signOut()).error);
    assert.equal((await auth.getSession()).data.session?.user.id, "a");
  });
});
test("다른 탭에서 다른 계정으로 로그인하면 이 탭도 그 계정으로 바뀐다", async () => {
  const [here, there] = tabs(2).map(channel => createLoginClient({ channel }));
  const users: (string | undefined)[] = [];
  there.auth.onAuthStateChange((event, session) => { if (event === "SIGNED_IN") users.push(session?.user.id); });
  await withServer([renewed("a"), renewed("b"), renewed("b")], async () => {
    await there.auth.getSession();
    await here.auth.getSession();
    await settled();
    assert.equal((await there.auth.getSession()).data.session?.user.id, "b");
  });
  assert.deepEqual(users, ["b"]);
});
test("로그인 화면을 보던 탭은 다른 탭의 로그인을 따라간다", async () => {
  const [here, there] = tabs(2).map(channel => createLoginClient({ channel }));
  const users: (string | undefined)[] = [];
  there.auth.onAuthStateChange((event, session) => { if (event === "SIGNED_IN") users.push(session?.user.id); });
  await withServer([{ status: 401 }, renewed("a"), renewed("a")], async () => {
    await there.auth.getSession();
    await here.auth.getSession();
    await settled();
  });
  assert.deepEqual(users, ["a"]);
});
