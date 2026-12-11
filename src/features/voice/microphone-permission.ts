// v2: 마이크 안내가 첫 실행에서 '홈에서 처음 마이크를 누를 때'로 옮겨 오면서, 이제는 안내를 거쳐 허용했을 때만 기록한다.
// 예전(v1)에는 '나중에 할게요'로 넘겨도 기록해서, 그 기록을 그대로 쓰면 새 안내를 한 번도 못 보는 사람이 생긴다.
const NOTICE_KEY = "here:microphone-notice:v2";
let noticedInTab = false;

export function microphoneNoticeSeen(): boolean {
  if (noticedInTab) return true;
  try { return localStorage.getItem(NOTICE_KEY) === "seen"; } catch { return false; }
}

// This only remembers the introduction, never grants or proves microphone access.
export function markMicrophoneNoticeSeen() {
  noticedInTab = true;
  try { localStorage.setItem(NOTICE_KEY, "seen"); } catch { /* In-memory fallback. */ }
}

export async function microphonePermission(nav: Pick<Navigator, "permissions">): Promise<PermissionState | "unknown"> {
  try {
    const result = await nav.permissions.query({ name: "microphone" as PermissionName });
    return result.state;
  } catch { return "unknown"; }
}

// Request access, then immediately release every track. No recorder or network call.
// Even if the screen is unmounted while the browser prompt is open, late streams are stopped.
export async function requestMicrophonePermission(devices: Pick<MediaDevices, "getUserMedia">): Promise<void> {
  const stream = await devices.getUserMedia({ audio: true });
  stream.getTracks().forEach(track => track.stop());
}

// One request per tab, including React Strict Mode's effect replay. Unknown permission
// implementations fall back to the explicit microphone button (e.g. gesture-only browsers).
let entryPermissionRequest: Promise<void> | undefined;
export function requestMicrophoneOnEntry(nav: Pick<Navigator, "permissions" | "mediaDevices">, secure: boolean): Promise<void> {
  if (!secure || !nav.mediaDevices?.getUserMedia) return Promise.resolve();
  return entryPermissionRequest ??= (async () => {
    const permission = await microphonePermission(nav);
    if (permission === "prompt") {
      await requestMicrophonePermission(nav.mediaDevices);
      markMicrophoneNoticeSeen();
    }
  })();
}

export function microphoneErrorMessage(error: unknown): string {
  const name = error instanceof Error ? error.name : "";
  if (name === "NotAllowedError" || name === "SecurityError") return "마이크 접근이 허용되지 않았어요. Chrome 주소창 왼쪽의 사이트 설정에서 마이크를 허용해 주세요. 이미 허용했다면 기기 설정에서 Chrome의 마이크 접근도 확인해 주세요.";
  if (name === "NotFoundError") return "브라우저에서 마이크 입력 장치를 찾지 못했어요. 기기의 소리 설정에서 입력 장치를 확인해 주세요.";
  if (name === "NotReadableError" || name === "AbortError") return "브라우저에서 마이크 입력 장치를 열지 못했어요. 다른 앱이 마이크를 사용 중인지와 기기의 마이크 접근 설정을 확인해 주세요.";
  return "마이크를 사용할 수 없어요. 브라우저의 사이트 권한과 기기의 마이크 접근 설정을 확인해 주세요.";
}

/** Stored notice history never proves permission. Recheck the browser on every microphone click. */
export function microphoneAskStep({ supported, permission }: {
  supported: boolean; permission?: PermissionState | "unknown";
}): "start" | "query" | "sheet" | "blocked" {
  if (!supported) return "blocked";
  if (permission === undefined) return "query";
  if (permission === "granted") return "start";
  return permission === "denied" ? "blocked" : "sheet";
}
