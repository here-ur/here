import { apiUrl, isApiConfigured } from "./api-url.ts";

export type LoginSession = { access_token: string; user: { id: string } };
/** SIGNED_IN은 이 탭이 보던 계정과 다른 계정으로 바뀌었을 때만 알린다. */
export type LoginEvent = "SIGNED_IN" | "SIGNED_OUT";
type Listener = (event: LoginEvent, session: LoginSession | null) => void;

export type LoginClient = { auth: {
  /** 지금 쓸 수 있는 토큰. 로그인하지 않았으면 session이 null, 서버에 닿지 못해 모르면 error. */
  getSession(): Promise<{ data: { session: LoginSession | null }; error: Error | null }>;
  /** 이 기기에서만 로그아웃한다. */
  signOut(): Promise<{ error: Error | null }>;
  onAuthStateChange(listener: Listener): { data: { subscription: { unsubscribe(): void } } };
} };

type TabMessage = { event: LoginEvent; userId?: string };
export type TabChannel = { postMessage(message: TabMessage): void; onmessage: ((event: MessageEvent<TabMessage>) => void) | null };

// 음성 통화(최대 5분)는 시작할 때 받은 토큰을 끝까지 쓴다. 통화 중에 만료되지 않게 넉넉히 남기고 바꾼다.
const RENEW_BEFORE_MS = 10 * 60_000;

/**
 * access token은 이 탭의 메모리에만 두고, refresh token은 자바스크립트가 읽지 못하는 쿠키로 서버와 브라우저만 주고받는다.
 * 갱신 요청은 중간에 끊지 않는다(keepalive). 서버가 토큰을 바꾼 뒤 새 쿠키를 받지 못하면 다시 로그인해야 하기 때문이다.
 */
export function createLoginClient({ channel, now = Date.now }: { channel?: TabChannel; now?: () => number } = {}): LoginClient {
  let current: { session: LoginSession; expiresAt: number } | null = null;
  let renewing: Promise<Error | null> | null = null;
  // 로그아웃한 뒤 늦게 도착한 갱신 응답이 세션을 되살리지 않게 한다.
  let generation = 0;
  const listeners = new Set<Listener>();
  const notify: Listener = (event, session) => { for (const listener of [...listeners]) listener(event, session); };

  async function renew(): Promise<Error | null> {
    const started = generation;
    let response: Response;
    try {
      response = await fetch(apiUrl("/api/auth/refresh"), { method: "POST", credentials: "include", cache: "no-store", keepalive: true });
    } catch { return Error("login_unreachable"); }
    if (started !== generation) return null;
    if (response.status === 401) { endSession(); return null; }
    if (!response.ok) return Error("login_unavailable");
    const body = await response.json().catch(() => null) as { accessToken?: unknown; expiresInSeconds?: unknown } | null;
    if (started !== generation) return null;
    if (typeof body?.accessToken !== "string" || typeof body.expiresInSeconds !== "number") return Error("login_invalid_response");
    const userId = userIdIn(body.accessToken);
    if (!userId) return Error("login_invalid_response");
    const previousUserId = current?.session.user.id;
    current = { session: { access_token: body.accessToken, user: { id: userId } }, expiresAt: now() + body.expiresInSeconds * 1000 };
    if (userId !== previousUserId) channel?.postMessage({ event: "SIGNED_IN", userId });
    if (previousUserId && userId !== previousUserId) notify("SIGNED_IN", current.session);
    return null;
  }
  /** 여러 곳에서 동시에 토큰을 찾아도 갱신은 한 번만 보낸다. */
  function renewOnce(): Promise<Error | null> {
    renewing ??= renew().finally(() => { renewing = null; });
    return renewing;
  }
  function endSession() {
    generation++;
    const wasSignedIn = current !== null;
    current = null;
    if (wasSignedIn) notify("SIGNED_OUT", null);
  }

  if (channel) channel.onmessage = ({ data }) => {
    if (data.event === "SIGNED_OUT") { endSession(); return; }
    // 다른 탭에서 로그인했다. 쿠키는 탭끼리 같이 쓰므로 이 탭도 그 계정의 토큰을 받는다.
    const previousUserId = current?.session.user.id;
    if (data.userId === previousUserId) return;
    void renewOnce().then(() => {
      if (current && !previousUserId) notify("SIGNED_IN", current.session);
    });
  };

  return { auth: {
    async getSession() {
      if (current && current.expiresAt - now() > RENEW_BEFORE_MS) return { data: { session: current.session }, error: null };
      const error = await renewOnce();
      // 서버에 잠깐 닿지 못해도 아직 만료되지 않은 토큰은 그대로 쓴다.
      if (error && current && current.expiresAt > now()) return { data: { session: current.session }, error: null };
      return { data: { session: error ? null : current?.session ?? null }, error };
    },
    async signOut() {
      try {
        const response = await fetch(apiUrl("/api/auth/logout"), { method: "POST", credentials: "include", cache: "no-store" });
        if (!response.ok) return { error: Error("logout_failed") };
      } catch { return { error: Error("logout_failed") }; }
      generation++;
      current = null;
      notify("SIGNED_OUT", null);
      channel?.postMessage({ event: "SIGNED_OUT" });
      return { error: null };
    },
    onAuthStateChange(listener) {
      listeners.add(listener);
      return { data: { subscription: { unsubscribe: () => { listeners.delete(listener); } } } };
    },
  } };
}

/** 토큰의 회원 ID(sub). 화면이 계정을 구분하는 데만 쓴다. 토큰이 맞는지는 서버가 확인한다. */
function userIdIn(accessToken: string): string | null {
  try {
    const payload = accessToken.split(".")[1].replaceAll("-", "+").replaceAll("_", "/");
    const claims = JSON.parse(atob(payload)) as { sub?: unknown };
    return typeof claims.sub === "string" && claims.sub ? claims.sub : null;
  } catch { return null; }
}

let client: LoginClient | null = null;

/** 이 탭의 로그인. 서버에서 그릴 때나 API 주소가 없으면 null. */
export function browserLogin(): LoginClient | null {
  if (typeof window === "undefined" || !isApiConfigured()) return null;
  client ??= createLoginClient({ channel: typeof BroadcastChannel === "undefined" ? undefined : new BroadcastChannel("here-login") });
  return client;
}
