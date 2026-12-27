import { apiFetch } from "../../lib/api-client.ts";
import type { LoginClient } from "../../lib/login-session.ts";

export type Entry = { kind: "login" } | { kind: "retry" } | { kind: "withdrawn" } |
  { kind: "withdrawal-pending"; id: string; until: string } | { kind: "member"; id: string };

// 시간 초과나 조회 실패만으로는 로그인이나 회원이 없다고 보지 않는다(다시 확인한다).
export async function checkEntry(client: LoginClient, timeoutMs = 10000): Promise<Entry> {
  const controller = new AbortController();
  let timer: ReturnType<typeof setTimeout> | undefined;
  const timeout = new Promise<Entry>(resolve => {
    timer = setTimeout(() => { controller.abort(); resolve({ kind: "retry" }); }, timeoutMs);
  });
  async function check(): Promise<Entry> {
    const { data, error } = await client.auth.getSession();
    if (error || controller.signal.aborted) return { kind: "retry" };
    if (!data.session) return { kind: "login" };
    const { id } = data.session.user;
    const response = await apiFetch(client, "/api/member", { signal: controller.signal }, id);
    if (!response.ok) return { kind: "retry" };
    const member = await response.json() as { status?: unknown; withdrawalDeadline?: unknown };
    // 탈퇴한 회원은 앱에 들이지 않는다. 유예기간(7일) 안이면 취소할지 묻고, 지났으면(차단 작업이 돌기 전이라도) 탈퇴로 본다.
    if (member.status === "withdrawn") return { kind: "withdrawn" };
    if (member.status === "withdrawal_pending") {
      if (typeof member.withdrawalDeadline !== "string") return { kind: "retry" };
      return { kind: "withdrawal-pending", id, until: new Date(member.withdrawalDeadline).toISOString() };
    }
    if (member.status === "member") return { kind: "member", id };
    if (member.status !== "not_registered") return { kind: "retry" };
    // 카카오·구글로 확인된 계정인지는 서버가 다시 본다.
    const registration = await apiFetch(client, "/api/member", { method: "POST", signal: controller.signal }, id);
    if (!registration.ok) return { kind: "retry" };
    const { registered } = await registration.json() as { registered?: unknown };
    return registered === true ? { kind: "member", id } : { kind: "retry" };
  }
  try { return await Promise.race([check(), timeout]); }
  catch { return { kind: "retry" }; }
  finally { clearTimeout(timer); }
}
