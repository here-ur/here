import assert from "node:assert/strict";
import type { LoginClient } from "./login-session.ts";

type Reply = { status?: number; body?: unknown };
export type ApiCall = { method: string; path: string; body?: unknown };

/** 테스트용 로그인 세션. auth에 넣은 함수가 있으면 그것을 쓴다. */
export function signedIn(userId: string, auth: object = {}): LoginClient {
  const getSession = async () => ({ data: { session: { access_token: "test-token", user: { id: userId } } }, error: null });
  return { auth: { getSession, ...auth } } as unknown as LoginClient;
}

/** task가 도는 동안 서버 API 대신 답한다. 보낸 요청 목록을 돌려준다. */
export async function withFakeApi(answer: (call: ApiCall) => Reply | Promise<Reply>, task: () => Promise<void>): Promise<ApiCall[]> {
  const calls: ApiCall[] = [];
  const previous = globalThis.fetch;
  globalThis.fetch = (async (input: string, init: RequestInit) => {
    assert.equal((init.headers as Record<string, string>).Authorization, "Bearer test-token");
    const call = { method: init.method ?? "GET", path: input, ...(init.body ? { body: JSON.parse(String(init.body)) } : {}) };
    calls.push(call);
    const { status = 200, body } = await answer(call);
    return new Response(body === undefined ? null : JSON.stringify(body), { status });
  }) as typeof fetch;
  try { await task(); } finally { globalThis.fetch = previous; }
  return calls;
}
