"use client";

import { TextArea } from "./ui/Controls";
import { Button } from "./ui/Button";
import { Fragment, useEffect, useId, useLayoutEffect, useRef, useState, useSyncExternalStore } from "react";
import { flushSync } from "react-dom";
import Image from "next/image";
import type { Msg } from "@/lib/log";
import { ChatMarkdown } from "@/lib/chat-markdown";
import { safeSearchSource, type SearchSource } from "@/lib/web-search-protocol";
import { COLORS, type ColorId, type Profile, josa } from "@/lib/onboarding";
import { catExpression } from "@/lib/cat-expression";
import Buddy, { type BuddyState } from "./Buddy";
import PoseCat from "./PoseCat";
import { useCatReactions } from "./use-cat-reactions";
import { classifyGesture, LOAF_AFTER_PX, LOAF_MS, purrsBetween, STROKE_START_PX } from "@/lib/cat-touch";
import { Icon } from "./art";
import { PawLoader } from "./ui/PawLoader";
import BubbleMenu, { type HeldRect, reactionLabel } from "./BubbleMenu";
import "./home-voice.css";
import "./home-chat.css";
import "./home-scene.css";

// 글 버튼은 홈을 유지한 채 입력창만 펼친다. 음성 버튼은 같은 자리에서 확장한다.
// 첨부(+)와 오른쪽 위 라이브러리 버튼은 11/11 회의에서 홈에서 빼기로 했다. 라이브러리는 메뉴로 들어간다.
// 홈은 메뉴 버튼·몽글이·하단 버튼만 남긴다. 몽글이가 AI라는 안내는 온보딩·메뉴·대화 기록에서 보여 준다.
// 배경과 고양이의 배치는 home-scene.css에서 관리한다.
// 하단 버튼 줄은 기본·글·음성 어느 상태에서도 같은 높이에 둔다(시선이 오르내리지 않게).

export type HomeVoiceControls = {
  state: BuddyState;
  connecting: boolean;
  listening: boolean;
  micOn: boolean;
  hasMic: boolean;
  error: string;
  sources?: SearchSource[];
  warning?: string;
  hearing?: boolean; // 사용자가 말하는 중(받아쓰기 중간 결과가 오는 동안)
  onEnd: () => void;
  onMic: () => void;
};

export type HomeChatControls = {
  open: boolean;
  messages: Msg[];
  history?: { loaded: boolean; loading: boolean; hasMore: boolean; error: string; onOlder: () => Promise<void> };
  draft: string;
  sending: boolean;
  error: string;
  state: BuddyState;
  onDraft: (value: string) => void;
  onSend: () => void;
  onRetry?: () => void;
  onClose: () => void;
};

/** 아래에서 올라오는 오돌토돌한 번짐. 고른 몽글이 빛의 색을 연하게 써서 캐릭터와 어울리게 하고,
 * 천천히 숨 쉬듯 부풀며 그 안에서 두 색이 오로라처럼 흐른다. */
export function Bloom({ color = "lavender", className = "h-[66%]", lively = false }: { color?: ColorId; className?: string; lively?: boolean }) {
  const id = `bloom${useId().replace(/[^a-zA-Z0-9]/g, "")}`;
  const c = COLORS.find((x) => x.id === color) ?? COLORS[0];
  return (
    <div aria-hidden="true" className={`pointer-events-none absolute inset-x-0 bottom-0 overflow-hidden ${className}`} style={{ maskImage: "linear-gradient(to bottom, transparent, black 18%)" }}>
      <svg className="absolute inset-0 size-full origin-bottom motion-safe:animate-bloom" style={lively ? { animationDuration: "6s" } : undefined} viewBox="0 300 390 544" preserveAspectRatio="xMidYMax slice">
        <defs>
          <radialGradient id={`${id}-g`} gradientUnits="userSpaceOnUse" cx="195" cy="857" r="475">
            <stop offset="0" stopColor={c.blob1} stopOpacity="0.62" />
            <stop offset="0.4" stopColor={c.base} stopOpacity="0.55" />
            <stop offset="0.72" stopColor={c.base} stopOpacity="0.46" />
            <stop offset="0.84" stopColor={c.blob2} stopOpacity="0.4" />
            <stop offset="0.91" stopColor={c.blob2} stopOpacity="0.26" />
            <stop offset="0.96" stopColor={c.light} stopOpacity="0.2" />
            <stop offset="1" stopColor={c.light} stopOpacity="0" />
          </radialGradient>
          <linearGradient id={`${id}-b`} gradientUnits="userSpaceOnUse" x1="0" y1="750" x2="0" y2="844">
            <stop offset="0" stopColor={c.light} stopOpacity="0" />
            <stop offset="1" stopColor={c.light} stopOpacity="0.7" />
          </linearGradient>
          {/* 번짐 가장자리를 오돌토돌하게: 노이즈로 픽셀을 살짝 흩뿌린다 */}
          <filter id={`${id}-n`} filterUnits="userSpaceOnUse" x="-40" y="260" width="470" height="640" colorInterpolationFilters="sRGB">
            <feTurbulence type="fractalNoise" baseFrequency="0.5" numOctaves="2" seed="11" result="n" />
            <feDisplacementMap in="SourceGraphic" in2="n" scale="50" xChannelSelector="R" yChannelSelector="G" />
          </filter>
        </defs>
        <rect x="-40" y="280" width="470" height="620" fill={`url(#${id}-g)`} filter={`url(#${id}-n)`} />
        <rect x="0" y="750" width="390" height="94" fill={`url(#${id}-b)`} />
      </svg>
      {/* 번짐 안에서 아주 느리게 흐르는 두 색 */}
      <div className="absolute -inset-x-1/4 bottom-[-15%] h-[80%] motion-safe:animate-aurora-a" style={{ background: `radial-gradient(38% 42% at 32% 62%, ${c.blob2}66, transparent 70%)`, animationDuration: lively ? "9s" : undefined }} />
      <div className="absolute -inset-x-1/4 bottom-[-15%] h-[80%] motion-safe:animate-aurora-b" style={{ background: `radial-gradient(36% 40% at 70% 70%, ${c.blob1}55, transparent 70%)`, animationDuration: lively ? "12s" : undefined }} />
    </div>
  );
}

/** 대화 날짜 칩: 올해면 연도를 빼고 "11월 28일 토요일", 오늘·어제는 그 말로. */
// 마이크 버튼 안 막대 넷이 맡는 소리 대역(lib/input-audio-meter.ts의 36대역 중 [시작, 끝)). 가운데 두 막대가 목소리 힘이 몰리는 낮은 대역이다.
const MIC_BAR_BANDS: Array<[number, number]> = [[8, 14], [0, 4], [4, 8], [14, 22]];
/** 음성 대화 중 듣는 동안 마이크 그림 자리에 놓이는 작은 막대 넷(2026-12-01 사용자 선택: 시안 2번).
 * 내가 말하면 실제 소리 크기만큼 막대가 오르내리고, 조용하면 낮게 깔려 가만히 있다.
 * `levels`는 마이크 입력의 대역별 세기. 동작 줄이기에서는 정해진 높이로 멈춰 있다. */
function MicBars({ levels }: { levels?: React.RefObject<Float32Array> }) {
  const ref = useRef<HTMLSpanElement>(null);
  useEffect(() => {
    const el = ref.current;
    if (!el || !levels || matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    const bars = Array.from(el.children) as HTMLElement[];
    let frame = 0;
    const tick = () => {
      const bands = levels.current;
      bars.forEach((bar, index) => {
        const [from, to] = MIC_BAR_BANDS[index];
        let sum = 0;
        for (let band = from; band < to; band++) sum += bands[band] ?? 0;
        bar.style.transform = `scaleY(${(0.22 + 0.78 * Math.min(1, (sum / (to - from)) * 1.25)).toFixed(3)})`;
      });
      frame = requestAnimationFrame(tick);
    };
    frame = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(frame);
  }, [levels]);
  return <span ref={ref} className="home-mic-bars" data-live={levels ? "" : undefined} aria-hidden="true"><i /><i /><i /><i /></span>;
}

/** 날짜 칩에 날짜 옆에 붙이는 시각(그날 처음 한 말의 시각). 예: "오후 3:12" */
function historyTime(at: string | number) {
  return new Date(at).toLocaleTimeString("ko-KR", { hour: "numeric", minute: "2-digit" });
}
function historyDate(at: string | number) {
  const day = new Date(at), now = new Date();
  const same = (a: Date, b: Date) => a.toDateString() === b.toDateString();
  if (same(day, now)) return "오늘";
  if (same(day, new Date(now.getFullYear(), now.getMonth(), now.getDate() - 1))) return "어제";
  return day.toLocaleDateString("ko-KR", { ...(day.getFullYear() === now.getFullYear() ? {} : { year: "numeric" }), month: "long", day: "numeric", weekday: "long" });
}

const noSubscribe = () => () => {};

export default function HomeScreen({
  profile,
  greet,
  headline,
  onVoice,
  onText,
  onMenu,
  menuButtonRef,
  voice,
  chat,
  notice,
  spotlight,
  nudge,
  banner,
  children,
  outputLevel,
  outputShape,
  inputLevels,
}: {
  outputLevel?: React.RefObject<number>;
  /** 마이크 입력의 대역별 세기(0~1, 낮은 소리부터). 있으면 화면 아래 이퀄라이저가 실제 내 말소리에 맞춰 움직인다. */
  inputLevels?: React.RefObject<Float32Array>;
  outputShape?: React.RefObject<import("@/lib/mouth-shape").MouthShape>;
  profile: Profile;
  greet: boolean; // 온보딩 직후 등장 모션
  headline?: string | null;
  spotlight?: React.ReactNode; // 기본 홈 위쪽에 작게 두는 것(오늘 해 볼 만한 것 시안). 대화 중에는 감춘다
  nudge?: React.ReactNode; // 쉬는 동안 하단 버튼 바로 위에 보여 주는 작은 카드(지금은 홈 첫 방문 안내 HomeHint)
  banner?: { text: string; error?: boolean }; // 메뉴에서 한 일의 진행·실패를 하단 버튼 위에 알린다(지금은 처음부터 다시 만들기)
  onVoice: (startedAt?: number) => void;
  onText: () => void;
  onMenu: () => void;
  menuButtonRef?: React.Ref<HTMLButtonElement>;
  voice?: HomeVoiceControls;
  chat: HomeChatControls;
  notice?: React.ReactNode;
  children?: React.ReactNode; // 메뉴·시트처럼 홈 위에 겹치는 것
}) {
  const micButtonRef = useRef<HTMLButtonElement>(null);
  const chatButtonRef = useRef<HTMLButtonElement>(null);
  const composerRef = useRef<HTMLTextAreaElement>(null);
  const sendButtonRef = useRef<HTMLButtonElement>(null);
  const frameRef = useRef<HTMLElement>(null);
  const messageListRef = useRef<HTMLDivElement>(null);
  // 대화 목록의 맨 아래를 보고 있는지(새 말풍선·늘어난 아래 여백에 맞춰 따라 내려갈지). 위로 스크롤하면 false가 된다.
  const followBottom = useRef(true);
  // 말풍선 꾹 누르기 메뉴(시안). 반응은 이 화면에만 남고 저장·전송하지 않는다.
  const [held, setHeld] = useState<{ key: string; rect: HeldRect } | null>(null);
  const [reactions, setReactions] = useState<Record<string, string>>({});
  const holdTimer = useRef<number | undefined>(undefined);
  const holdStart = useRef<{ x: number; y: number } | null>(null);
  useEffect(() => () => window.clearTimeout(holdTimer.current), []);
  const wasVoiceActive = useRef(Boolean(voice));
  const name = profile.companion;
  const expression = catExpression(chat.messages.findLast((message) => message.role === "user")?.content ?? "", Boolean(notice));
  const hasMessages = chat.open && !voice && (chat.messages.length > 0 || chat.sending || Boolean(chat.history));
  const chatting = chat.open && !voice; // 글 대화 중: 몽글이를 입력창 바로 위로 작게 옮긴다
  const yawning = voice?.state === "yawning"; // 음성을 열기 직전 하품(dev #39). 끝나면 연결 상태로 넘어간다
  // 처음 들어갈 때는 하품을 마친 뒤 커진다. 이미 커진 뒤(오류 뒤 다시 시도)의 하품은 그 크기 그대로 한다.
  const [grown, setGrown] = useState(false);
  const expanded = Boolean(voice) && (!yawning || grown);
  // Calm tone draft: ?tone=calm or ?tone=calm-b switches the home styles in home-scene.css. No parameter keeps today's home.
  const toneParam = useSyncExternalStore(noSubscribe, () => new URLSearchParams(window.location.search).get("tone"), () => null);
  const tone = toneParam === "calm" || toneParam === "calm-b" ? toneParam : undefined;
  if (expanded !== grown) setGrown(expanded);
  const resting = !chat.open && !voice; // 기본 홈: 글 없이 몽글이와 배경 움직임으로 대화를 권한다
  const bottomRef = useRef<HTMLDivElement>(null);
  const actionsRef = useRef<HTMLDivElement>(null);
  const canSend = chat.open && Boolean(chat.draft.trim());
  // 보낼 때: 보내기 버튼이 꾹 눌리며 화살표가 위로 쏙 올라가고, 내 말은 입력창에서 위로 떠오른다(data-pending).
  function send() {
    if (!canSend) return; // 답을 기다리는 중에도 이어서 보낼 수 있다(차례대로 보낸다)
    const button = sendButtonRef.current;
    if (button) { button.removeAttribute("data-fly"); void button.offsetWidth; button.setAttribute("data-fly", ""); }
    chat.onSend();
  }
  // 대화 목록이 처음 그려진 뒤부터만 새 말풍선이 들어오는 움직임을 켠다(열 때 이미 있던 대화가 한꺼번에 움직이지 않게).
  useEffect(() => {
    if (!hasMessages) return;
    const frame = requestAnimationFrame(() => requestAnimationFrame(() => messageListRef.current?.setAttribute("data-ready", "")));
    return () => cancelAnimationFrame(frame);
  }, [hasMessages]);

  // 쉬는 홈에서만 고양이가 혼자 논다: 심심하면 발을 핥고, 오래 두면 웅크려 잔다(동그란 눈으로 갸웃하기는 2026-11-17에 뺐다).
  // 예전 누르기 반응(깜짝·울기·하악·째려보며 깨기)은 2026-11-17에 뺐다. 대신 쓰다듬기(src/lib/cat-touch.ts): 쓰다듬으면 '골골',
  // 충분히 쓰다듬으면 식빵 자세. 누르기는 자고 있을 때 조용히 깨우기만 한다(눈 깜박임은 뺐다). 대화 중에는 기존 Buddy 상태를 그대로 쓴다.
  const [napping, setNapping] = useState(false);
  const [catTouches, setCatTouches] = useState(0); // 손을 대면 쉬는 타이머(발 핥기·잠)를 처음부터 다시 센다
  const catTapRef = useRef<HTMLDivElement>(null);
  const catGesture = useRef<{ id: number; x: number; y: number; at: number; moved: number; stroking: boolean } | null>(null);
  // 손을 떼며 여러 번 쓰다듬어도 이어서 센다: 마지막 쓰다듬기에서 1.5초 안에 다시 쓰다듬으면 거리를 더한다.
  const catStroke = useRef({ distance: 0, lastAt: 0, loafed: false });
  const homeCat = useCatReactions(resting && napping ? "sleep" : "base");
  const { play: catPlay } = homeCat;
  useEffect(() => {
    if (!resting || napping) return;
    const timers = [
      window.setTimeout(() => { if (!catGesture.current) catPlay([["groom", 4400]]); }, 32000),
      window.setTimeout(() => { if (!catGesture.current) setNapping(true); }, 75000),
    ];
    return () => timers.forEach((timer) => window.clearTimeout(timer));
  }, [resting, napping, catPlay, catTouches]);
  function wakeForTalk() { setNapping(false); homeCat.reset(); }

  /** 쓰다듬는 손끝 근처에 '골골'을 띄운다. 화면 그리기만 하는 장식이라 상태 대신 DOM에 바로 붙였다 지운다. */
  function purrAt(clientX: number, clientY: number) {
    const box = catTapRef.current;
    if (!box || window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    const rect = box.getBoundingClientRect();
    const el = document.createElement("span");
    el.className = "home-purr";
    el.textContent = "골골";
    el.setAttribute("aria-hidden", "true");
    el.style.left = `${clientX - rect.left}px`;
    el.style.top = `${clientY - rect.top - 18}px`;
    el.style.setProperty("--dx", `${Math.round((Math.random() - 0.5) * 36)}px`);
    box.appendChild(el);
    window.setTimeout(() => el.remove(), 1000);
  }
  /** 손가락이 고양이 칸 안(가장자리 8% 안쪽)에 있는지. 칸 밖으로 나간 손가락으로는 쓰다듬기를 세지 않는다. */
  function insideCat(clientX: number, clientY: number) {
    const r = catTapRef.current?.getBoundingClientRect();
    if (!r) return false;
    const inset = r.width * 0.08;
    return clientX > r.left + inset && clientX < r.right - inset && clientY > r.top + inset && clientY < r.bottom - inset;
  }
  function endStroke() {
    catStroke.current.lastAt = performance.now();
    setCatTouches((n) => n + 1);
  }
  function cancelGesture() {
    const g = catGesture.current;
    catGesture.current = null;
    if (g?.stroking) endStroke();
  }
  // 쓰다듬는 도중에 글·음성이 열리면(쉬는 상태가 끝나면) 손짓을 정리한다.
  useEffect(() => {
    if (!resting) catGesture.current = null;
  }, [resting]);
  const catHandlers = {
    onPointerDown: (event: React.PointerEvent<HTMLDivElement>) => {
      if (!resting || event.button !== 0 || catGesture.current) return;
      try { event.currentTarget.setPointerCapture(event.pointerId); } catch { /* 이미 끝난 손가락이면 잡지 않아도 된다 */ }
      catGesture.current = { id: event.pointerId, x: event.clientX, y: event.clientY, at: performance.now(), moved: 0, stroking: false };
      setCatTouches((n) => n + 1); // 손을 대면 쉬는 타이머(발 핥기·잠)를 다시 센다
    },
    onPointerMove: (event: React.PointerEvent<HTMLDivElement>) => {
      const g = catGesture.current;
      if (!resting || !g || g.id !== event.pointerId) return;
      const step = Math.hypot(event.clientX - g.x, event.clientY - g.y);
      g.x = event.clientX; g.y = event.clientY; g.moved += step;
      if (g.moved <= STROKE_START_PX) return;
      const stroke = catStroke.current;
      if (!g.stroking) {
        g.stroking = true;
        if (performance.now() - stroke.lastAt > 1500) { stroke.distance = 0; stroke.loafed = false; }
        if (napping) setNapping(false);
        // 식빵 자세로 골골거리는 중이면 그대로 두고, 다른 동작(발 핥기 등)이면 기본 자세로 돌린다.
        if (homeCat.busy && homeCat.pose !== "purr") homeCat.reset();
      }
      if (!insideCat(event.clientX, event.clientY)) return;
      const before = stroke.distance;
      stroke.distance += step;
      for (let i = purrsBetween(before, stroke.distance); i > 0; i--) purrAt(event.clientX, event.clientY);
      if (!stroke.loafed && stroke.distance >= LOAF_AFTER_PX) { stroke.loafed = true; catPlay([["purr", LOAF_MS]]); }
    },
    onPointerUp: (event: React.PointerEvent<HTMLDivElement>) => {
      const g = catGesture.current;
      if (!g || g.id !== event.pointerId) return;
      catGesture.current = null;
      if (!resting) return;
      const kind = classifyGesture(g.moved, performance.now() - g.at);
      // 누르기: 자고 있으면 째려보지 않고 조용히 깨기만 한다.
      if (kind === "tap" && napping) setNapping(false);
      else if (g.stroking) endStroke();
    },
    onPointerCancel: cancelGesture,
    onLostPointerCapture: (event: React.PointerEvent<HTMLDivElement>) => { if (catGesture.current?.id === event.pointerId) cancelGesture(); },
  };

  useEffect(() => {
    if (wasVoiceActive.current && !voice && !chat.open) micButtonRef.current?.focus({ preventScroll: true });
    wasVoiceActive.current = Boolean(voice);
  }, [voice, chat.open]);

  useEffect(() => {
    if (!chat.open) return;
    const frame = requestAnimationFrame(() => composerRef.current?.focus({ preventScroll: true }));
    return () => cancelAnimationFrame(frame);
  }, [chat.open]);

  useEffect(() => {
    const viewport = window.visualViewport;
    const syncHeight = () => frameRef.current?.style.setProperty("--home-visible-height", `${viewport?.height ?? window.innerHeight}px`);
    syncHeight();
    viewport?.addEventListener("resize", syncHeight);
    window.addEventListener("resize", syncHeight);
    return () => {
      viewport?.removeEventListener("resize", syncHeight);
      window.removeEventListener("resize", syncHeight);
    };
  }, []);

  useEffect(() => {
    // 스크롤은 입력창까지 이어지고, 마지막 메시지는 고양이 위까지 올려 읽을 수 있다.
    const frame = frameRef.current;
    const bottom = bottomRef.current;
    const actions = actionsRef.current;
    if (!frame || !bottom || !actions) return;
    const sync = () => {
      const bottomSpace = frame.clientHeight - bottom.offsetTop;
      const composerSpace = bottomSpace - actions.offsetTop;
      frame.style.setProperty("--home-bottom-space", `${bottomSpace}px`);
      frame.style.setProperty("--home-composer-space", `${composerSpace}px`);
      frame.style.setProperty("--home-message-clearance", `${actions.offsetTop + 16}px`);
      // 아래 여백은 입력창을 연 뒤(작은 고양이가 나타난 뒤)에야 제 크기가 된다. 맨 아래를 보고 있었다면 늘어난 여백만큼 다시 내려,
      // 마지막 말풍선이 고양이 뒤에 남지 않게 한다(스크롤해서 위를 보는 중이면 건드리지 않는다).
      const list = messageListRef.current;
      if (list && followBottom.current) list.scrollTop = list.scrollHeight;
    };
    sync();
    const observer = new ResizeObserver(sync);
    observer.observe(frame);
    observer.observe(bottom);
    observer.observe(actions);
    return () => observer.disconnect();
  }, []);

  useLayoutEffect(() => {
    const input = composerRef.current;
    if (!input) return;
    const resize = () => {
      // Empty drafts always use the shared single-line height. A placeholder can
      // wrap while the voice capsule collapses; it must not make the field taller.
      input.style.height = "";
      if (input.value) input.style.height = `${Math.min(input.scrollHeight, 104)}px`;
    };
    resize();
    let width = input.clientWidth;
    const observer = new ResizeObserver(() => {
      // Remeasure actual text after width transitions or viewport changes, while
      // ignoring the height changes made by resize itself.
      if (input.clientWidth === width) return;
      width = input.clientWidth;
      resize();
    });
    observer.observe(input);
    return () => observer.disconnect();
  }, [chat.draft, chat.open]);

  const beforePrepend = useRef<{ height: number; top: number } | null>(null);
  const lastVisibleMessage = useRef<string | undefined>(undefined);
  const wheelAt = useRef(0);
  const touchStart = useRef<number | null>(null);
  const lastMessage = chat.messages.at(-1);
  const lastKey = lastMessage?.id ?? (lastMessage ? `${lastMessage.role}:${lastMessage.content}` : undefined);
  useLayoutEffect(() => {
    const list = messageListRef.current;
    if (!list) { lastVisibleMessage.current = undefined; return; }
    if (beforePrepend.current && !chat.history?.loading) {
      list.scrollTop = beforePrepend.current.top + list.scrollHeight - beforePrepend.current.height;
      beforePrepend.current = null;
    } else if (lastKey !== lastVisibleMessage.current && (followBottom.current || !lastVisibleMessage.current)) {
      list.scrollTop = list.scrollHeight;
    }
    lastVisibleMessage.current = lastKey;
  }, [lastKey, chat.messages.length, chat.history?.loading, chat.open]);
  async function older() {
    const list = messageListRef.current;
    if (!list || !chat.history || chat.history.loading || beforePrepend.current) return;
    if (chat.history.loaded && !chat.history.hasMore && !chat.history.error) return;
    beforePrepend.current = { height: list.scrollHeight, top: list.scrollTop };
    await chat.history.onOlder();
  }

  function expandText() {
    // 사용자 클릭 안에서 포커스를 옮겨 모바일에서도 키보드가 바로 열린다.
    wakeForTalk();
    flushSync(onText);
    composerRef.current?.focus({ preventScroll: true });
  }

  function collapseText() {
    composerRef.current?.blur();
    flushSync(chat.onClose);
    chatButtonRef.current?.focus({ preventScroll: true });
  }

  function openHeld(key: string, el: HTMLElement) {
    const frame = frameRef.current;
    if (!frame || held) return;
    const box = el.getBoundingClientRect(), outer = frame.getBoundingClientRect();
    composerRef.current?.blur();
    navigator.vibrate?.(8);
    setHeld({ key, rect: { top: box.top - outer.top, left: box.left - outer.left, right: outer.right - box.right, width: box.width, height: box.height } });
  }
  function cancelHold(el?: HTMLElement | null) {
    window.clearTimeout(holdTimer.current);
    holdStart.current = null;
    el?.removeAttribute("data-pressing");
  }
  /** 손가락(펜)으로 0.45초 누르면 메뉴를 연다. 움직이면(스크롤) 취소한다. 마우스는 오른쪽 클릭으로 연다. */
  function holdProps(key: string) {
    return {
      onPointerDown: (event: React.PointerEvent<HTMLElement>) => {
        if (event.pointerType === "mouse") return;
        const el = event.currentTarget;
        cancelHold(el);
        holdStart.current = { x: event.clientX, y: event.clientY };
        el.setAttribute("data-pressing", "");
        holdTimer.current = window.setTimeout(() => { cancelHold(el); openHeld(key, el); }, 450);
      },
      onPointerMove: (event: React.PointerEvent<HTMLElement>) => {
        const start = holdStart.current;
        if (start && Math.hypot(event.clientX - start.x, event.clientY - start.y) > 8) cancelHold(event.currentTarget);
      },
      onPointerUp: (event: React.PointerEvent<HTMLElement>) => cancelHold(event.currentTarget),
      onPointerCancel: (event: React.PointerEvent<HTMLElement>) => cancelHold(event.currentTarget),
      onPointerLeave: (event: React.PointerEvent<HTMLElement>) => cancelHold(event.currentTarget),
      onContextMenu: (event: React.MouseEvent<HTMLElement>) => { event.preventDefault(); cancelHold(event.currentTarget); openHeld(key, event.currentTarget); },
    };
  }
  const heldIndex = held && chat.open && !voice ? chat.messages.findIndex((m, i) => String(m.id ?? i) === held.key) : -1;
  const heldMessage = heldIndex >= 0 ? chat.messages[heldIndex] : null;
  function closeHeld() {
    setHeld(null);
    messageListRef.current?.focus({ preventScroll: true });
  }

  return (
    <main ref={frameRef} className="app-frame home-screen home-scene text-cat-ink motion-safe:animate-fade" data-text-open={chat.open} data-has-messages={hasMessages} data-tone={tone} data-voice={Boolean(voice)}>
      <div className="home-scene-artwork" aria-hidden="true">
        <div className="home-scene-background">
          <Image src="/home/yellow-landscape.png" alt="" fill sizes="(max-width: 430px) 100vw, 430px" preload />
        </div>
      </div>
      {/* 온보딩의 빛이 하얗게 걷히며 홈이 나타난다 */}
      {greet && <div aria-hidden="true" className="pointer-events-none absolute inset-0 z-30 bg-white motion-safe:animate-unveil motion-reduce:hidden" />}

      <header className="home-header absolute inset-x-0 z-10 flex h-14 items-center justify-between px-gutter">
        <Button ref={menuButtonRef} variant="plain" onClick={onMenu} aria-label="메뉴" className="home-chrome-button ui-press grid size-12 place-items-center rounded-full">
          <Icon name="menu" size={22} />
        </Button>
      </header>

      <div className={`home-intro absolute inset-x-gutter top-[18%] flex flex-col items-center text-center ${voice || hasMessages ? "home-intro-quiet" : ""}`} aria-hidden={Boolean(voice || hasMessages)}>
        {/* 실제 기억에 연결되는 문구가 있을 때만 표시. 기본 인사는 없음. */}
        {headline && <h1 className="min-h-[2.6em] max-w-80 whitespace-pre-line text-t8 leading-relaxed font-medium tracking-tight text-balance">{headline}</h1>}
      </div>

      {notice && <div className="home-safety absolute inset-x-gutter top-[18%] z-10">{notice}</div>}
      {spotlight && resting && !notice && <div className="absolute inset-x-gutter top-[calc(env(safe-area-inset-top)+76px)] z-10">{spotlight}</div>}

      {hasMessages && <div ref={messageListRef} className="home-messages" role="log" aria-label="대화 내용" aria-live="off" tabIndex={0}
        onScroll={e => { const el=e.currentTarget; followBottom.current=el.scrollHeight-el.scrollTop-el.clientHeight<80; }}
        onWheel={e => { const now=Date.now(); const fresh=now-wheelAt.current>180; wheelAt.current=now; if(e.deltaY<0 && e.currentTarget.scrollTop<=4 && fresh) void older(); }}
        onTouchStart={e => { touchStart.current=e.currentTarget.scrollTop<=4?e.touches[0].clientY:null; }}
        onTouchEnd={e => { if(touchStart.current!==null && e.changedTouches[0].clientY-touchStart.current>45) void older(); touchStart.current=null; }}>
        {chat.history && <div className="home-history-status">
          {chat.history.loading ? <PawLoader size={10} gap={5} label="이전 대화를 불러오고 있어요" className="text-[#85591B]" /> : chat.history.error ?
            <span role="alert" className="home-history-error">{chat.history.error}<Button variant="tonal" tone="ink" size="medium" className="home-history-retry" onClick={()=>void older()}><Icon name="refresh" size={15} />다시 불러오기</Button></span> :
            chat.history.hasMore || !chat.messages.length ? <>
            <Icon name="paw" size={28} className="home-history-paw" />
            {chat.history.hasMore ?
              <Button variant="plain" className="home-history-pill" onClick={()=>void older()}>당겨서 이전 대화 보기</Button> :
              <span className="home-history-pill">이야기를 시작하면 여기에 대화가 남아요</span>}
          </> : null}
        </div>}
        {chat.messages.map((message, index) => <Fragment key={message.id ?? index}>
          {message.at && (index===0 || new Date(message.at).toDateString()!==new Date(chat.messages[index-1].at??0).toDateString()) &&
            <time className="home-history-date" dateTime={new Date(message.at).toISOString()}><span className="home-history-chip"><b>{historyDate(message.at)}</b>{historyTime(message.at)}</span></time>}
          <div className="home-message" data-role={message.role} data-reacted={(message.role === "assistant" && reactions[String(message.id ?? index)]) ? "" : undefined} data-pending={(chat.sending && index === chat.messages.length - 1 && message.role === "user") || undefined}>
          <span className="sr-only">{message.role === "user" ? "나" : name}: </span>
          {message.role === "assistant"
            ? <div className="home-message-bubble" {...holdProps(String(message.id ?? index))}><ChatMarkdown content={message.content} />
                {reactions[String(message.id ?? index)] && <span className="home-reaction" role="img" aria-label={`내 반응: ${reactionLabel(reactions[String(message.id ?? index)])}`}>{reactions[String(message.id ?? index)]}</span>}</div>
            : <p {...holdProps(String(message.id ?? index))}>{message.content}</p>}
        </div></Fragment>)}
        {chat.sending && <p className="sr-only">{josa(name, "이", "가")} 생각하는 중</p>}
      </div>}
      {/* 위로 올린 대화는 머리 쪽에서 흐려지며 메뉴 버튼 뒤로 지나간다(레퍼런스의 위쪽 흐림). */}
      {hasMessages && <div className="home-messages-top" aria-hidden="true" />}

      <div className="home-character-wrap absolute inset-x-gutter flex flex-col items-center" data-hidden={chatting} aria-hidden={chatting}>
        {/* 하품(음성 열기 전 2.4초) 동안은 키우지 않고 제자리에서 하품만 한다. 연결을 시작하면 그때 커진다. */}
        <div className={`home-buddy ${expanded ? "home-buddy-expanded" : ""}`}>
          <div ref={catTapRef} className="home-cat-tap" data-touchable={resting || undefined}
            {...catHandlers}>
            {/* TODO(calm tone): every face today keeps the half-closed lids of the original art. A relaxed listening face
                (eyes comfortably open, a faint smile) needs new artwork; see public/home/README.md. */}
            <PoseCat
              pose={resting ? homeCat.pose : "base"}
              fx={resting ? homeCat.fx : undefined}
              cue={homeCat.cue}
              size={320}
              yawning={yawning}
              buddy={{
                shape: profile.shape,
                color: profile.color,
                accessory: profile.accessory,
                outputLevel, outputShape,
                expression,
                // 하품 동안 기본 자세는 감춰지므로 평소(idle) 표정 그대로 두어, 바꿔 끼우는 순간 눈 모양이 달라 보이지 않게 한다.
                state: yawning ? "idle" : voice?.state ?? chat.state,
                bob: true,
                tap: chat.open && !voice ? chat.draft.length : undefined,
                hearing: voice ? Boolean(voice.hearing) : undefined,
                voice: Boolean(voice),
              }}
            />
          </div>
        </div>
      </div>

      <div ref={bottomRef} className="home-bottom absolute inset-x-5 bottom-[max(32px,env(safe-area-inset-bottom))] flex flex-col gap-3">
        {voice?.sources && voice.sources.length > 0 && <nav aria-label="검색 출처" className="flex max-h-24 gap-2 overflow-auto rounded-r3 bg-white/90 px-3 py-2">
          {voice.sources.map(safeSearchSource).filter((source): source is SearchSource => Boolean(source)).map((source, index) => <a key={`${source.url}-${index}`} href={source.url} target="_blank" rel="noopener noreferrer" referrerPolicy="no-referrer" className="inline-flex min-h-10 max-w-48 shrink-0 items-center rounded-r2 px-2 text-t3 text-cat-ink underline underline-offset-4 focus-visible:outline-2 focus-visible:outline-offset-2"><span className="truncate">{source.title}</span></a>)}
        </nav>}
        {voice?.warning && !voice.error && <p role="status" className="rounded-r3 bg-white/90 px-4 py-3 text-t3 text-pretty text-cat-muted">{voice.warning}</p>}
        {voice?.error && <p role="alert" className="rounded-r3 bg-white/90 px-4 py-3 text-t3 text-pretty text-[#C42A23]">{voice.error}</p>}
        {chat.error && !voice && <p role="alert" className="rounded-r3 bg-white/90 px-4 py-3 text-t3 text-pretty text-[#C42A23]">{chat.error}</p>}
        {chat.onRetry && !voice && <Button variant="tonal" type="button" onClick={chat.onRetry}>답변 다시 받기</Button>}
        {banner && <p key={banner.error ? "alert" : "status"} role={banner.error ? "alert" : "status"} className={`rounded-r3 bg-white/90 px-4 py-3 text-t3 text-pretty ${banner.error ? "text-[#C42A23]" : "text-cat-muted"}`}>{banner.text}</p>}
        {nudge && resting && <div>{nudge}</div>}
        {chatting && (
          <div aria-hidden="true" className="home-chat-buddy">
            <Buddy shape={profile.shape} color={profile.color} accessory={profile.accessory} size={134.4} outputLevel={outputLevel} outputShape={outputShape} expression={expression} state={chat.state} tap={chat.draft.length} />
            {/* 답을 기다리는 동안 고양이 머리 옆에서 점 세 개 말풍선이 나오고, 답이 오면 고양이 쪽으로 들어간다. */}
            <span className="home-chat-thinking" data-on={chat.sending || undefined}>{[0, 1, 2].map((dot) => <i key={dot} style={{ animationDelay: `${dot * 160}ms` }} />)}</span>
          </div>
        )}
        <div ref={actionsRef} role="group" aria-label={voice ? "음성 대화" : chat.open ? "메시지 작성" : "대화 시작"} className="home-actions">
          <form className="home-compose" data-open={chat.open} onSubmit={(event) => { event.preventDefault(); send(); }}>
            <div className="home-compose-content" inert={!chat.open} aria-hidden={!chat.open}>
              <label htmlFor="home-text-draft" className="sr-only">{name}에게 하고 싶은 말</label>
              <TextArea ref={composerRef} id="home-text-draft" rows={1} maxLength={800} value={chat.draft} tabIndex={chat.open ? 0 : -1} placeholder={`${name}에게 이야기해요…`} autoComplete="off" enterKeyHint="send"
                onChange={(event) => chat.onDraft(event.target.value)}
                onKeyDown={(event) => {
                  if (event.key === "Escape") { event.preventDefault(); collapseText(); return; }
                  if (event.key !== "Enter" || event.shiftKey || event.nativeEvent.isComposing || event.keyCode === 229) return;
                  event.preventDefault();
                  send();
                }}
              />
              {/* 글자 칸 오른쪽 끝의 검정 동그라미: 비어 있으면 닫기(X), 적기 시작하면 보내기(화살표)로 바뀐다. */}
              <span className="home-compose-end" data-send={canSend}>
                <Button variant="plain" type="button" onClick={collapseText} disabled={canSend} tabIndex={chat.open && !canSend ? 0 : -1} aria-hidden={canSend} aria-label="입력창 닫기" className="home-compose-close ui-press grid place-items-center rounded-full"><Icon name="close" size={18} /></Button>
                <Button ref={sendButtonRef} variant="plain" type="button" onClick={send} disabled={!canSend} tabIndex={canSend ? 0 : -1} aria-hidden={!canSend} aria-label="메시지 보내기" className="home-send ui-press grid place-items-center rounded-full"><Icon name="send" size={20} /></Button>
              </span>
            </div>
            <Button variant="tonal"
              ref={chatButtonRef}
              type="button"
              onClick={expandText}
              disabled={voice?.connecting}
              tabIndex={chat.open ? -1 : 0}
              aria-label="글로 이야기하기"
              aria-expanded={chat.open}
              aria-controls="home-text-draft"
              aria-hidden={chat.open}
              className="home-text-toggle home-action-icon ui-press grid size-14 place-items-center rounded-full disabled:opacity-40"
            >
              <Icon name="chat" />
            </Button>
          </form>
          <div className="home-right-action">
            <div className="home-mic-action">
            <div className="home-voice-pill" data-expanded={Boolean(voice)}>
              <div className="home-voice-end" inert={!voice} aria-hidden={!voice}>
                <Button variant="plain" type="button" id="home-voice-end" onClick={voice?.onEnd} tabIndex={voice ? 0 : -1} aria-label="음성 대화 종료" className="ui-press grid size-12 shrink-0 place-items-center rounded-full bg-[#E5484D] text-white">
                  <Icon name="close" size={20} />
                </Button>
                <span className="h-8 w-px shrink-0 bg-cat-line" />
              </div>
              <Button variant="fill"
                ref={micButtonRef}
                type="button"
                onClick={voice ? voice.onMic : event => { wakeForTalk(); onVoice(event.timeStamp); }}
                disabled={chat.sending || Boolean(voice && (voice.connecting || (!voice.hasMic && !voice.error)))}
                // 이름이 지금 할 일(끄기·켜기)을 말하므로 aria-pressed는 두지 않는다. 함께 쓰면 '마이크 끄기, 선택됨'처럼 상태가 거꾸로 읽힌다.
                aria-label={voice ? voice.error ? "음성 연결 다시 시도" : voice.micOn ? "마이크 끄기" : "마이크 켜기" : `${josa(name, "과", "와")} 음성 대화 시작`}
                aria-expanded={Boolean(voice)}
                className="home-mic home-action-icon ui-press grid size-14 shrink-0 place-items-center rounded-full disabled:opacity-40"
                data-off={Boolean(voice && !voice.micOn && !voice.error)}
              >
                {voice?.listening ? <MicBars levels={inputLevels} /> : <Icon name={voice && !voice.micOn && !voice.error ? "micOff" : "mic"} size={26} />}
              </Button>
            </div>
            </div>
          </div>
        </div>
      </div>
      {heldMessage && held && <BubbleMenu
        message={heldMessage}
        rect={held.rect}
        when={heldMessage.at ? `${historyDate(heldMessage.at)} ${historyTime(heldMessage.at)}` : ""}
        reaction={reactions[held.key]}
        onReact={(emoji) => {
          setReactions(list => { const next = { ...list }; if (next[held.key] === emoji) delete next[held.key]; else next[held.key] = emoji; return next; });
          closeHeld();
        }}
        onClose={closeHeld}
      />}
      {children}
    </main>
  );
}
