import test from "node:test";
import assert from "node:assert/strict";
import { signedIn, withFakeApi } from "../../lib/fake-api.ts";
import { cancelWithdrawal, formatWithdrawalDeadline, withdrawMember, WITHDRAWAL_GRACE_DAYS, WITHDRAW_DONE_MESSAGE } from "./member-withdrawal.ts";

test("탈퇴 취소 마감은 한국 시간 오전·오후로 보여 준다", () => {
  assert.equal(WITHDRAWAL_GRACE_DAYS, 7);
  assert.equal(formatWithdrawalDeadline(new Date("2026-12-03T06:30:00Z")), "12월 3일 오후 3시");
  assert.equal(formatWithdrawalDeadline(new Date("2026-12-03T15:00:00Z")), "12월 4일 오전 12시");
  assert.equal(formatWithdrawalDeadline(new Date("2026-12-31T03:00:00Z")), "12월 31일 오후 12시");
  assert.match(WITHDRAW_DONE_MESSAGE, /7일 안에 다시 로그인하면 취소/);
});

test("탈퇴는 서버가 받았을 때만 성공이고, 장애면 던진다", async () => {
  const calls = await withFakeApi(() => ({ status: 204 }), async () => { assert.equal(await withdrawMember(signedIn("a")), "ok"); });
  assert.deepEqual(calls, [{ method: "DELETE", path: "/api/member" }]);
  await withFakeApi(() => ({ status: 403, body: { error: "회원이 아님" } }), async () => { assert.equal(await withdrawMember(signedIn("a")), "not_member"); });
  await withFakeApi(() => ({ status: 503, body: { error: "잠시 뒤" } }), async () => { await assert.rejects(withdrawMember(signedIn("a")), /withdraw_failed/); });
});
test("탈퇴 취소는 기간이 지났는지, 신청한 적이 없는지를 구분한다", async () => {
  const cancel = async (status: number, body?: unknown) => {
    let result: string | undefined;
    await withFakeApi(() => ({ status, body }), async () => { result = await cancelWithdrawal(signedIn("a")); });
    return result;
  };
  assert.equal(await cancel(204), "ok");
  assert.equal(await cancel(409, { code: "expired" }), "expired");
  assert.equal(await cancel(409, { code: "not_withdrawn" }), "not_withdrawn");
  assert.equal(await cancel(403, {}), "not_member");
  await assert.rejects(cancel(503, {}), /cancel_failed/);
});
