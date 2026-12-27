import { apiUrl } from "./api-url.ts";
import type { LoginClient } from "./login-session.ts";

type ApiRequest = { method?: "GET" | "POST" | "PUT" | "DELETE"; body?: unknown; signal?: AbortSignal };

/** 로그인한 계정으로 서버 API를 부른다. 화면은 DB를 직접 부르지 않는다.
 * userId를 주면 지금 세션이 그 계정일 때만 보낸다(그사이 다른 탭에서 계정이 바뀌었으면 던진다). */
export async function apiFetch(client: LoginClient, path: `/api/${string}`, { method = "GET", body, signal }: ApiRequest = {}, userId?: string): Promise<Response> {
  const { data, error } = await client.auth.getSession();
  const session = data?.session;
  if (error || !session) throw Error("api_session_missing");
  if (userId && session.user.id !== userId) throw Error("api_identity_changed");
  return fetch(apiUrl(path), {
    method,
    headers: { Authorization: `Bearer ${session.access_token}`, ...(body === undefined ? {} : { "Content-Type": "application/json" }) },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    cache: "no-store", signal,
  });
}

/** 실패 응답의 code. 본문이 JSON이 아니면 undefined. */
export async function errorCode(response: Response): Promise<string | undefined> {
  const body = await response.json().catch(() => null) as { code?: unknown } | null;
  return typeof body?.code === "string" ? body.code : undefined;
}
