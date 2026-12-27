import { apiUrl } from "../../lib/api-url.ts";
import type { LoginClient } from "../../lib/login-session.ts";

export type SocialProvider = "kakao" | "google";
export const providerName = { kakao: "카카오", google: "구글" } as const;

/** 탈퇴가 확정된 계정. 파기 전 1년 동안은 같은 계정으로 다시 들어오거나 가입할 수 없다. */
export const WITHDRAWN_MESSAGE = "탈퇴한 계정이에요. 탈퇴하고 1년 동안은 같은 계정으로 다시 로그인하거나 가입할 수 없어요.";

/** 로그인을 시작할 주소. 서버에 닿지 않으면 브라우저 오류 화면으로 보내지 않고 앱 안에서 안내한다. */
export async function socialSignInUrl(client: LoginClient, provider: SocialProvider, timeoutMs = 8000): Promise<string> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  const timeout = new Promise<false>(resolve => { timer = setTimeout(() => resolve(false), timeoutMs); });
  const reachable = await Promise.race([client.auth.getSession().then(({ error }) => !error), timeout]).finally(() => clearTimeout(timer));
  if (!reachable) throw new Error(`${providerName[provider]} 로그인에 연결하지 못했어요. 다시 시도해 주세요.`);
  return apiUrl(`/api/auth/login/${provider}`);
}

export type LoginResult = "cancelled" | "withdrawn" | "failed";
/** 로그인을 마치지 못했을 때 서버가 주소에 붙여 보낸 이유. 모르는 값은 실패로 본다. */
export function loginResultIn(search: string): LoginResult {
  const result = new URLSearchParams(search).get("login");
  return result === "cancelled" || result === "withdrawn" ? result : "failed";
}
