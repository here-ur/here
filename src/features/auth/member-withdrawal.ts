import { apiFetch, errorCode } from "../../lib/api-client.ts";
import type { LoginClient } from "../../lib/login-session.ts";

/** 탈퇴 유예기간(2026-11-26, 사용자 결정, 팀 확인 전). 이 안에 다시 로그인하면 탈퇴를 취소할 수 있다(0027).
 * 지나면 DB 작업이 로그인을 막고(finalize_withdrawals), 그 뒤 1년이 지나면 파기한다(임시 정책). */
export const WITHDRAWAL_GRACE_DAYS = 7;

/** 지금 로그인한 회원을 탈퇴시킨다. 서버가 탈퇴 시각을 남기고, 그 뒤로 이 계정의 다른 API를 막는다. 실패하면 던진다. */
export async function withdrawMember(client: LoginClient, signal?: AbortSignal): Promise<"ok" | "not_member"> {
  const response = await apiFetch(client, "/api/member", { method: "DELETE", signal });
  if (response.ok) return "ok";
  if (response.status === 403) return "not_member";
  throw Error("withdraw_failed");
}

export type CancelResult = "ok" | "expired" | "not_withdrawn" | "not_member";
/** 유예기간 안의 탈퇴를 취소한다. 실패하면 던진다. */
export async function cancelWithdrawal(client: LoginClient, signal?: AbortSignal): Promise<CancelResult> {
  const response = await apiFetch(client, "/api/member/withdrawal", { method: "DELETE", signal });
  if (response.ok) return "ok";
  if (response.status === 403) return "not_member";
  const code = await errorCode(response);
  if (response.status === 409 && (code === "expired" || code === "not_withdrawn")) return code;
  throw Error("cancel_failed");
}

/** "11월 26일 오후 3시" (한국 시간). 취소할 수 있는 때를 사람이 읽기 쉽게 보여 준다. */
export function formatWithdrawalDeadline(deadline: Date): string {
  // 오전/오후 표기는 런타임마다 다르게 나와서(AM·PM) 한국 시간을 직접 계산한다(한국은 서머타임이 없다).
  const kst = new Date(deadline.getTime() + 9 * 3_600_000);
  const hour = kst.getUTCHours();
  return `${kst.getUTCMonth() + 1}월 ${kst.getUTCDate()}일 ${hour < 12 ? "오전" : "오후"} ${hour % 12 || 12}시`;
}

export const WITHDRAW_DONE_MESSAGE = `탈퇴를 신청했어요. ${WITHDRAWAL_GRACE_DAYS}일 안에 다시 로그인하면 취소할 수 있어요.`;
