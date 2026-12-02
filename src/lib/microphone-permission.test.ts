import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { markMicrophoneNoticeSeen, microphoneAskStep, microphoneNoticeSeen, microphonePermission, requestMicrophonePermission, requestMicrophoneOnEntry, microphoneErrorMessage } from "./microphone-permission.ts";

test("권한 조회는 마이크를 열지 않고 브라우저 미지원도 처리한다", async () => {
  for (const state of ["granted", "denied", "prompt"] as const) {
    const nav = { permissions: { query: async (input: {name: string}) => { assert.equal(input.name, "microphone"); return { state }; } } };
    assert.equal(await microphonePermission(nav as unknown as Navigator), state);
  }
  assert.equal(await microphonePermission({} as Navigator), "unknown");
  assert.equal(await microphonePermission({ permissions: { query: async () => { throw Error(); } } } as unknown as Navigator), "unknown");
});

test("초기 허용은 늦게 허용된 스트림도 즉시 정지하고 권한 거절은 그대로 반환한다", async () => {
  let resolve!: (stream: MediaStream) => void;
  let stopped = 0;
  const request = requestMicrophonePermission({ getUserMedia: async constraints => {
    assert.deepEqual(constraints, { audio: true });
    return new Promise<MediaStream>(r => { resolve = r; });
  } });
  assert.equal(stopped, 0);
  resolve({ getTracks: () => [{ stop: () => stopped++ }, { stop: () => stopped++ }] } as unknown as MediaStream);
  await request;
  assert.equal(stopped, 2);
  await assert.rejects(requestMicrophonePermission({ getUserMedia: async () => { throw Error("denied"); } }));
});

test("안내 확인은 저장소 사용 불가 상태에서도 같은 탭에서 기억한다", () => {
  assert.equal(microphoneNoticeSeen(), false);
  markMicrophoneNoticeSeen();
  assert.equal(microphoneNoticeSeen(), true);
});

test("앱 진입 때 브라우저 권한을 요청하고 마이크 버튼에는 수동 재시도 흐름을 유지한다", () => {
  const page = readFileSync(new URL("../app/page.tsx", import.meta.url), "utf8");
  assert.match(page, /<MicrophonePermissionOnEntry \/>/);
  assert.match(page, /useMicrophoneAsk\(startVoice/);
  assert.match(page, /onVoice=\{toVoice\}/);
  assert.doesNotMatch(page, /연결하는 중/);
  const ask = readFileSync(new URL("../app/MicrophoneAsk.tsx", import.meta.url), "utf8");
  assert.match(ask, /마이크 사용 허용/);
  assert.match(ask, /지금은 글로 이야기할게요/);
  // 저장된 안내 여부가 아니라 실제 권한으로 판단한다.
  assert.doesNotMatch(ask, /microphoneNoticeSeen\(\)/);
  assert.match(ask, /requestMicrophoneOnEntry\(navigator, window.isSecureContext\)/);
  assert.match(ask, /microphoneAskStep\(/);
  assert.doesNotMatch(ask, /MediaRecorder|fetch\(/);
});

test("허용하면 바로 음성 대화가 시작되므로, 안내는 녹음·전송하지 않는다고 말하지 않고 목소리를 AI 서비스로 보낸다고 알린다", () => {
  const ask = readFileSync(new URL("../app/MicrophoneAsk.tsx", import.meta.url), "utf8");
  const desc = ask.match(/<p className="mic-ask-desc">([^<]*)<\/p>/)?.[1] ?? "";
  assert.match(desc, /음성 대화를 시작/);
  assert.match(desc, /AI 서비스로 보내요/);
  assert.doesNotMatch(desc, /녹음|전송하지 않/);
  // 허용 뒤 시트가 돌려주려는 마이크 버튼은 연결 중에 눌리지 않으므로, 시트를 닫고 음성을 시작한 다음 포커스를 따로 옮긴다.
  const allow = ask.slice(ask.indexOf("async function allow"), ask.indexOf("const element"));
  assert.match(allow, /flushSync\(\(\) => \{ setSheet\(null\); start\(\); \}\)[\s\S]*focusVoice\?\.\(\)/);
  const page = readFileSync(new URL("../app/page.tsx", import.meta.url), "utf8");
  assert.match(page, /getElementById\("home-voice-end"\)/);
  const home = readFileSync(new URL("../app/HomeScreen.tsx", import.meta.url), "utf8");
  assert.match(home, /id="home-voice-end"/);
});

test("마이크 버튼은 저장된 안내 여부와 무관하게 실제 권한을 조회하고 미지원·거절은 연결하지 않는다", () => {
  assert.equal(microphoneAskStep({ supported: false }), "blocked");
  assert.equal(microphoneAskStep({ supported: true }), "query");
  assert.equal(microphoneAskStep({ supported: true, permission: "granted" }), "start");
  assert.equal(microphoneAskStep({ supported: true, permission: "denied" }), "blocked");
  assert.equal(microphoneAskStep({ supported: true, permission: "prompt" }), "sheet");
  assert.equal(microphoneAskStep({ supported: true, permission: "unknown" }), "sheet");
});

test("안내 시트에서 '지금은 글로'를 고르면 확인 기록을 남기지 않아 다음에 마이크를 누르면 다시 묻는다", () => {
  const ask = readFileSync(new URL("../app/MicrophoneAsk.tsx", import.meta.url), "utf8");
  const textStart = ask.indexOf("onText={");
  const textAction = ask.slice(textStart, ask.indexOf("onClose={", textStart));
  assert.ok(textAction.length > 0);
  assert.doesNotMatch(textAction, /markMicrophoneNoticeSeen/);
  // 수동 허용은 스트림 확인 뒤 기록한다.
  const allow = ask.slice(ask.indexOf("async function allow"), ask.indexOf("const element"));
  assert.match(allow, /requestMicrophonePermission[\s\S]*markMicrophoneNoticeSeen/);
});


test("진입 권한 요청은 미결정일 때 한 번만 실행하고 Strict Mode 중복 호출도 스트림을 바로 해제한다", async () => {
  let state: PermissionState = "denied";
  let requested = 0, stopped = 0;
  const nav = { permissions: { query: async () => ({state}) }, mediaDevices: { getUserMedia: async () => {
    requested++;
    return { getTracks: () => [{ stop: () => stopped++ }] };
  } } } as unknown as Navigator;
  await requestMicrophoneOnEntry(nav, false);
  assert.equal(requested, 0);
  // Other module instances simulate fresh tabs for the already granted/denied cases.
  for (const permission of ["denied", "granted", "unknown"] as const) {
    const fresh = await import(`./microphone-permission.ts?entry=${permission}`);
    const query = permission === "unknown" ? async () => { throw Error(); } : async () => ({state:permission});
    await fresh.requestMicrophoneOnEntry({ ...nav, permissions: {query} } as unknown as Navigator, true);
    assert.equal(requested, 0);
  }
  state = "prompt";
  await Promise.all([requestMicrophoneOnEntry(nav, true), requestMicrophoneOnEntry(nav, true)]);
  assert.equal(requested, 1);
  assert.equal(stopped, 1);
});

test("권한 거절·장치 없음·장치 사용 중의 안내를 구분한다", () => {
  assert.match(microphoneErrorMessage(new DOMException("", "NotAllowedError")), /사이트 설정/);
  assert.match(microphoneErrorMessage(new DOMException("", "NotFoundError")), /입력 장치를 찾지 못/);
  assert.match(microphoneErrorMessage(new DOMException("", "NotReadableError")), /다른 앱/);
});
