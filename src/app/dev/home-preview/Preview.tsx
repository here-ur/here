"use client";
import { useEffect, useRef, useState } from "react";
import { waitForCatYawn } from "@/features/cat/cat-yawn";
import HomeScreen from "../../../features/home/HomeScreen";
import Drawer from "../../../features/home/Drawer";
import Settings from "../../../features/home/Settings";
import { PageReveal } from "../../ui/PageReveal";
import Customize from "../../../features/cat/Customize";
import Friends from "../../../features/help/Friends";
import ComingSoon, { type SoonFeature } from "../../../features/help/ComingSoon";
import ReportPreview from "../report-preview/Preview";
import HomeHint from "../../../features/onboarding/HomeHint";
import { DEFAULT_COMPANION, type Profile } from "@/lib/onboarding";
import type { QuotaStatus } from "@/lib/quota-status";
import type { Msg } from "@/lib/log";
import { INPUT_BANDS, createInputAudioMeter } from "@/features/cat/input-audio-meter";

// 글 무제한·음성 잔여 시간의 여러 상태를 확인한다. 실제 앱은 /api/quota에서 받아 온다.
const SAMPLE_RESET = Math.floor((Date.now() + 9 * 3600000) / 86400000 + 1) * 86400 - 9 * 3600;
const sampleQuota = (chatUsed: number, voice?: [day: number, month: number]): QuotaStatus => ({
  chat: { limit: null, used: chatUsed }, realtime: { limit: 60, used: 0 }, resetAt: SAMPLE_RESET,
  ...(voice ? { voice: { call_limit_seconds: 300, active_call: false, day: { limit_seconds: 600, used_seconds: voice[0], reset_at: SAMPLE_RESET }, month: { limit_seconds: 1800, used_seconds: voice[1], reset_at: SAMPLE_RESET + 20 * 86400 } } } : {}),
});
const QUOTA_CASES = [
  { key: "full", label: "그대로", status: sampleQuota(0, [0, 0]) },
  { key: "ok", label: "넉넉", status: sampleQuota(9, [204, 780]) },
  { key: "low", label: "적음", status: sampleQuota(35, [510, 1290]) },
  { key: "out", label: "다 씀", status: sampleQuota(120, [600, 1500]) },
] as const;

// 글 대화의 안내 칩("대화는 30일 동안 남아요")과 날짜 칩(오늘·어제·날짜)을 보려는 예시 대화.
const SAMPLE_NOW = Date.now();
const DAY = 86400000;
const SAMPLE_REPLIES = ["그랬구나. 조금 더 얘기해 줄래?", "음, 그럴 수 있지. 그래서 어떻게 했어?", "오늘 그 얘기 해 줘서 좋다."];
const SAMPLE_HISTORY = { loaded: true, loading: false, hasMore: false, error: "", onOlder: async () => {} };
const SAMPLE_EARLIER = [
  { role: "user" as const, content: "오늘 회의가 너무 길었어.", at: SAMPLE_NOW - 5 * DAY },
  { role: "assistant" as const, content: "길었구나. 끝나고 뭐 했어?", at: SAMPLE_NOW - 5 * DAY + 20000 },
  { role: "user" as const, content: "그냥 집에 와서 누워 있었어.", at: SAMPLE_NOW - 5 * DAY + 60000 },
  { role: "assistant" as const, content: "그것도 괜찮지. 누워 있으니까 좀 풀렸어?", at: SAMPLE_NOW - 5 * DAY + 80000 },
  { role: "user" as const, content: "어제 얘기한 보드게임 모임 다녀왔어.", at: SAMPLE_NOW - DAY },
  { role: "assistant" as const, content: "다녀왔구나. 어땠어?", at: SAMPLE_NOW - DAY + 20000 },
];

export default function Preview() {
  const [menu, setMenu] = useState(false);
  // 메뉴의 음성 잔여 시간을 메뉴를 연 채로 여러 상태로 바꿔 본다.
  const [quotaCase, setQuotaCase] = useState<(typeof QUOTA_CASES)[number]["key"]>("ok");
  const [screen, setScreen] = useState<"home" | "library" | "insight" | "friends">("home");
  const [soon, setSoon] = useState<{ feature: SoonFeature; n: number } | null>(null);
  const [customize, setCustomize] = useState(false);
  const [settings, setSettings] = useState(false);
  const [profile, setProfile] = useState<Profile>({ nickname: "", companion: DEFAULT_COMPANION, shape: "cloud", color: "lavender", voice: "marin", style: "listen" });
  const [previewControls, setPreviewControls] = useState(true);
  const [open, setOpen] = useState(false);
  const [draft, setDraft] = useState("");
  // 보내면 내 말이 붙고 고양이 옆에 생각 중 말풍선이 뜬 뒤, 2.4초 뒤 예시 답이 붙는다(실제 API 호출 없음).
  const [sending, setSending] = useState(false);
  const [sent, setSent] = useState<Msg[]>([]);
  const replyTimer = useRef<number | undefined>(undefined);
  useEffect(() => () => window.clearTimeout(replyTimer.current), []);
  function previewSend() {
    const text = draft.trim();
    if (!text) return;
    setSent(list => [...list, { role: "user", content: text, at: Date.now() }]);
    setDraft("");
    setSending(true);
    window.clearTimeout(replyTimer.current);
    replyTimer.current = window.setTimeout(() => {
      setSent(list => [...list, { role: "assistant", content: SAMPLE_REPLIES[list.length % SAMPLE_REPLIES.length], at: Date.now() }]);
      setSending(false);
    }, 2400);
  }
  const [voice, setVoice] = useState(false); // 마이크 버튼으로 음성 모드 모양만 확인한다(실제 연결 없음, 하품은 실제와 같은 시간)
  const [micOn, setMicOn] = useState(true);
  // 실제 홈처럼 마이크를 누르면 2.4초 하품한 뒤 듣기 모양으로 넘어간다(연결·마이크 권한 없음). 동작 줄이기면 바로 넘어간다.
  const [yawning, setYawning] = useState(false);
  const yawnRequest = useRef<AbortController | null>(null);
  useEffect(() => () => yawnRequest.current?.abort(), []);
  async function startVoice() {
    yawnRequest.current?.abort();
    const controller = new AbortController();
    yawnRequest.current = controller;
    const reduced = matchMedia("(prefers-reduced-motion: reduce)").matches;
    setYawning(!reduced);
    try { await waitForCatYawn(controller.signal, reduced); } catch { return; }
    if (yawnRequest.current === controller) { yawnRequest.current = null; setYawning(false); void startMicTap(); }
  }
  // 음성 모드 모양을 볼 때 이 기기의 마이크를 열어 이퀄라이저가 실제 내 목소리에 반응하는지 확인한다.
  // 소리는 화면의 막대 높이를 정하는 데만 쓰고 어디에도 보내거나 저장하지 않는다(음성 연결·AI 호출 없음).
  const inputLevels = useRef<Float32Array>(new Float32Array(INPUT_BANDS));
  const micTap = useRef<{ stream: MediaStream; meter: ReturnType<typeof createInputAudioMeter> } | null>(null);
  function stopMicTap() {
    micTap.current?.meter.close();
    micTap.current?.stream.getTracks().forEach(track => track.stop());
    micTap.current = null;
  }
  async function startMicTap() {
    stopMicTap();
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true } });
      const meter = createInputAudioMeter(bands => { inputLevels.current = bands; });
      meter.attach(stream);
      micTap.current = { stream, meter };
    } catch { /* 마이크를 허용하지 않으면 막대는 낮게 깔린 채로 둔다. */ }
  }
  useEffect(() => stopMicTap, []);
  function endVoice() { yawnRequest.current?.abort(); yawnRequest.current = null; setYawning(false); setVoice(false); stopMicTap(); }
  const [mode, setMode] = useState<"first" | "return" | "memory">("first");
  const [hint, setHint] = useState(true); // 첫 만남에서만 보이는 홈 첫 방문 안내
  const headline = mode === "memory" ? "그 종이접기, 요즘도 해?\n뭐 만들었는지 얘기 좀 해 봐." : null;
  function openScreen(next: typeof screen) {
    setMenu(false);
    setOpen(false);
    setVoice(false);
    setScreen(next);
  }

  if (screen === "friends") {
    const who = { name: profile.companion, shape: profile.shape, color: profile.color, accessory: profile.accessory };
    return <Friends who={who} onBack={() => openScreen("home")} preview />;
  }

  return <>{previewControls && <div className="fixed left-2 top-2 z-50 flex gap-2 rounded-xl bg-white p-2 text-sm text-black shadow">
    {([ ["first", "첫 만남"], ["return", "재방문"], ["memory", "기억 연결"] ] as const).map(([value, label]) => <button key={value} aria-pressed={mode === value} onClick={() => setMode(value)} className="rounded-lg border px-3 py-2 aria-pressed:bg-slate-200">{label}</button>)}
    <button onClick={() => setPreviewControls(false)} aria-label="미리보기 도구 숨기기">×</button>
  </div>}<HomeScreen
    profile={profile}
    greet={false} headline={headline}
    nudge={mode === "first" && hint ? <HomeHint name={profile.companion} onDismiss={() => setHint(false)} /> : undefined}
    onVoice={() => { setHint(false); setOpen(false); setMicOn(true); setVoice(true); void startVoice(); }} onText={() => { setHint(false); setOpen(true); }} onMenu={() => { setHint(false); setMenu(true); }}
    voice={voice ? { state: yawning ? "yawning" : micOn ? "listening" : "idle", connecting: yawning, listening: !yawning && micOn, micOn, hasMic: true, error: "", onEnd: endVoice, onMic: () => { micTap.current?.stream.getTracks().forEach(track => { track.enabled = !micOn; }); setMicOn(!micOn); } } : undefined}
    inputLevels={inputLevels}
    chat={{ open, draft, sending, error: "", state: sending ? "thinking" : "idle", onDraft: setDraft, onClose: () => setOpen(false), onSend: previewSend, history: SAMPLE_HISTORY, messages: open ? [
      ...SAMPLE_EARLIER,
      { role: "user", content: "테스트 화면: 내가 좋아하는 게임과 음료는?", at: SAMPLE_NOW - 60000 },
      { role: "assistant", at: SAMPLE_NOW - 40000, content: "가장 좋아하는 보드게임은 **아줄**, 음료는 **따뜻한 보리차**였어.\n\n- 타일 한 장\n- 이야기 한 조각\n\n| 게임 | 음료 |\n| --- | --- |\n| 아줄 | 따뜻한 보리차 |\n\n`테스트 코드`도 읽기 쉽게 보여." },
      ...sent,
    ] : [] }}
  >
    <Drawer open={menu} onClose={() => setMenu(false)} onCustomize={() => setCustomize(true)} onLibrary={() => { setOpen(false); setVoice(false); setScreen("library"); }} onHelp={() => { setMenu(false); setSoon({ feature: "help", n: Date.now() }); }} onFriends={() => { setMenu(false); setSoon({ feature: "friends", n: Date.now() }); }} onSettings={() => setSettings(true)} covered={settings || customize || screen !== "home"}
      key={quotaCase}
      loadQuota={async () => QUOTA_CASES.find(c => c.key === quotaCase)!.status} />
    {menu && <div className="fixed bottom-1 left-2 z-50 flex gap-0.5 whitespace-nowrap rounded-lg bg-white/95 p-0.5 text-[11px] font-semibold text-black shadow">
      {QUOTA_CASES.map(c => <button key={c.key} aria-pressed={quotaCase === c.key} onClick={() => setQuotaCase(c.key)} className="rounded px-1.5 py-1 aria-pressed:bg-slate-200">{c.label}</button>)}
    </div>}
    {/* 실제 앱(page.tsx)과 같이 리포트·설정·캐릭터 꾸미기를 메뉴 위에 같은 전환으로 연다. */}
    {screen !== "home" && <PageReveal key={screen} label="리포트" onClosed={() => setScreen("home")} covered={customize} className="report-reveal">
      {(close) => <ReportPreview initialMode={screen} onBack={close} onDecorate={() => setCustomize(true)} />}
    </PageReveal>}
    {settings && <Settings profile={profile} covered={customize} onClose={() => setSettings(false)} onCustomize={() => setCustomize(true)} onSignOut={() => setSettings(false)} onReset={() => setSettings(false)}
      onWithdraw={async () => false} onSaveNickname={async (nickname) => { setProfile(p => ({ ...p, nickname })); return true; }}
      onSaveCompanion={async (companion) => { setProfile(p => ({ ...p, companion })); return true; }} />}
    <ComingSoon soon={soon} onDone={() => setSoon(null)} />
    {customize && <Customize profile={profile} onClose={() => setCustomize(false)} onSave={(next) => { setProfile(next); return true; }} onGarden={() => setSoon({ feature: "garden", n: Date.now() })} />}
  </HomeScreen></>;
}
