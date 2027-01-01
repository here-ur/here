import test from "node:test";
import assert from "node:assert/strict";
import { apiFetch, errorCode } from "./api-client.ts";
import { signedIn, withFakeApi } from "./fake-api.ts";

test("로그인한 계정의 토큰과 JSON을 서버에 보낸다", async () => {
  const calls = await withFakeApi(() => ({ status: 204 }), async () => {
    const response = await apiFetch(signedIn("a"), "/api/profile", { method: "PUT", body: { companion: "후추" } }, "a");
    assert.equal(response.status, 204);
  });
  assert.deepEqual(calls, [{ method: "PUT", path: "/api/profile", body: { companion: "후추" } }]);
});
test("세션이 없거나 그사이 다른 계정이 됐으면 보내지 않는다", async () => {
  const calls = await withFakeApi(() => ({}), async () => {
    const signedOut = signedIn("a", { getSession: async () => ({ data: { session: null }, error: null }) });
    await assert.rejects(apiFetch(signedOut, "/api/profile"), /api_session_missing/);
    await assert.rejects(apiFetch(signedIn("b"), "/api/profile", {}, "a"), /api_identity_changed/);
  });
  assert.deepEqual(calls, []);
});
test("실패 응답이 JSON이 아니어도 오류 코드 확인이 깨지지 않는다", async () => {
  assert.equal(await errorCode(new Response("<html>", { status: 502 })), undefined);
  assert.equal(await errorCode(new Response('{"code":"expired"}', { status: 409 })), "expired");
});
