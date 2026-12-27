import test from "node:test";
import assert from "node:assert/strict";
import { signedIn } from "../../lib/fake-api.ts";
import { loginResultIn, socialSignInUrl } from "./social-auth.ts";

const session = (error: Error | null) => ({ getSession: async () => ({ data: { session: null }, error }) });

test("로그인 버튼은 서버의 로그인 시작 주소로 보낸다", async () => {
  const client = signedIn("a", session(null));
  assert.equal(await socialSignInUrl(client, "kakao"), "/api/auth/login/kakao");
  assert.equal(await socialSignInUrl(client, "google"), "/api/auth/login/google");
});
test("서버에 닿지 않으면 이동하지 않고 앱 안에서 안내한다", async () => {
  await assert.rejects(socialSignInUrl(signedIn("a", session(Error("offline"))), "kakao"), /카카오 로그인에 연결하지 못했어요/);
  await assert.rejects(socialSignInUrl(signedIn("a", { getSession: () => new Promise(() => {}) }), "google", 5), /구글 로그인에 연결하지 못했어요/);
});
test("로그인을 마치지 못한 이유는 정해진 값만 받는다", () => {
  assert.equal(loginResultIn("?login=cancelled"), "cancelled");
  assert.equal(loginResultIn("?login=withdrawn"), "withdrawn");
  assert.equal(loginResultIn("?login=<script>"), "failed");
  assert.equal(loginResultIn(""), "failed");
});
