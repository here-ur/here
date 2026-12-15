"use client";

import { Button } from "../../app/ui/Button";
import { useCallback, useEffect, useId, useRef, useState, useSyncExternalStore } from "react";
import { type Session, loadLog, loadStoredSessions } from "@/lib/log";
import { gardenWeather } from "@/lib/garden";
import { josa } from "@/lib/onboarding";
import {
  type DayStat,
  type SkyId,
  MOOD_LABEL,
  SKY_IDS,
  applySkyResults,
  effectiveSky,
  loadReport,
  loadSkyChoice,
  localDate,
  type WeekCell,
  weekCells,
  pendingSkyDays,
  requestReportSky,
  saveReport,
  saveSkyChoice,
  setMySky,
  shiftDate,
  syncReport,
  topWords,
} from "@/lib/report";
import { type StoredLetter, LETTER_READY, letterAfter, letterPlan, letterWeek, loadLetter, requestReportLetter, saveLetter } from "@/features/report/report-letter";
import { ACTIVITY_CHANGED } from "@/features/memory/activity-outbox";
import { Icon } from "../../app/art";
import { Crisis109, Shell, type Who } from "../chat/Conversation";
import Garden from "../cat/Garden";
import SkyBackdrop from "./SkyBackdrop";
import { Dialog } from "../../app/ui/Dialog";
import { BackButton } from "../../app/ui/BackButton";
import { MoodFace } from "./mood";
import "./report.css";

const WEEKDAY = ["일", "월", "화", "수", "목", "금", "토"];
const WEEKDAY_FULL = ["일요일", "월요일", "화요일", "수요일", "목요일", "금요일", "토요일"];

// 화면에는 날씨 대신 표정으로 보여 준다. 안쪽 이름(sky)은 저장 형식과 맞춰 그대로 둔다.
const skyLabel = (id: SkyId) => MOOD_LABEL[id];

function dateParts(date: string) {
  const [y, m, d] = date.split("-").map(Number);
  return { y, m, d, weekday: new Date(y, m - 1, d).getDay() };
}

// 구름 정원(보류 중)의 위 줄.
const GardenHeader = ({ title, back, onBack }: { title: string; back: string; onBack: () => void }) => (
  <header className="here-navbar absolute inset-x-0 top-[calc(env(safe-area-inset-top)+12px)] z-10 flex h-14 items-center justify-between px-gutter">
    <Button variant="plain" onClick={onBack} aria-label={back} className="ui-press grid size-12 place-items-center rounded-full bg-white/72 text-[#1F2A55] shadow-[0_2px_10px_rgba(28,38,80,.05)] backdrop-blur-md">
      <Icon name="back" size={22} />
    </Button>
    <h1 className="text-t6 font-bold outline-none">{title}</h1>
    <span className="size-12" />
  </header>
);

// 화면이 열릴 때 카드가 위에서부터 차례로 올라온다(동작 줄이기에서는 움직이지 않는다).
const STAGGER = "motion-safe:[&>*]:animate-screen-in [&>*:nth-child(2)]:[animation-delay:50ms] [&>*:nth-child(3)]:[animation-delay:100ms] [&>*:nth-child(4)]:[animation-delay:150ms] [&>*:nth-child(n+5)]:[animation-delay:200ms]";

// 계정에 저장한 대화 숫자를 두 화면으로 나눠 보여 준다.
// 구름 정원(mode "insight", 보류 중): 쌓이는 이야기·씨앗·도감·앨범. 탭 없이 한 화면이고 예전 모양 그대로다.
// 리포트(mode "library"): 한 주가 한 쪽이다. 표정 줄(누르면 표정 고르기 팝업) · 요즘 내 머릿속 · 편지(준비 중, 예시). 시안(Figma 993:66)을 따른다.
export type ReportMode = "insight" | "library";

/** 편지 카드에 보여 줄 것. text: AI가 쓴 편지, crisis: 힘든 이야기가 있어 쓰지 않은 주, state: 쓰는 중·실패. */
export type LetterView = { text?: string; crisis?: boolean; state?: "writing" | "failed" };

export type ReportViewProps = {
  syncError?: string;
  mode: ReportMode;
  who: Who;
  days: DayStat[];
  sessions: Session[];
  now: number;
  choice: "on" | "off" | null;
  skyState: "idle" | "picking" | "failed";
  onBack: () => void;
  /** '이야기하러 가기'류 버튼: 리포트를 닫고 홈으로 간다. 없으면 뒤로와 같다. */
  onTalk?: () => void;
  onPickSky: (date: string, sky: SkyId | undefined) => void;
  onChoice: (choice: "on" | "off") => void;
  onArchive?: () => void;
  /** 이번 주 편지. 넘기지 않으면(편지 기능 준비 중) 예시 편지와 "준비 중" 안내를 보여 준다. 넘기면 글이나 상태·동의 여부에 맞는 안내를 보여 준다. */
  letter?: LetterView;
  onSeed?: (opener: string) => void;
  onDecorate?: () => void;
};

/** 리포트·구름 정원 화면. 저장·요청은 하지 않아서 개발 미리보기에서도 그대로 쓴다. */
export function ReportView(props: ReportViewProps) {
  if (props.mode === "insight") return <GardenScreen {...props} />;
  return <LibraryView {...props} />;
}

function GardenScreen({ syncError, who, days, now, onBack, onSeed, onDecorate }: ReportViewProps) {
  return (
    <Shell color={who.color} bloom="soft">
      {/* 정원은 화면 전체에 움직이는 하늘을 깔고, 카드를 반투명하게 띄운다. */}
      <SkyBackdrop weather={gardenWeather(days, now)} color={who.color} />
      <GardenHeader title="구름 정원" back="처음 화면으로" onBack={onBack} />
      <div className="absolute inset-x-0 top-[calc(env(safe-area-inset-top)+80px)] bottom-0 overflow-y-auto px-gutter pb-10">
        {syncError && <p role="status" className="mb-3 text-t2 text-ios-secondary">{syncError}</p>}
        <div className={STAGGER}><Garden who={who} days={days} now={now} onSeed={onSeed} onDecorate={onDecorate} /></div>
        <p className="mt-6 flex items-start justify-center gap-text text-t2 text-pretty text-ios-secondary">
          <Icon name="lock" size={14} />
          최근 30일 대화는 홈의 글 대화에서 볼 수 있어요. 날짜별 숫자와 하늘 기록은 계정에 최대 1년 남아요.
        </p>
      </div>
    </Shell>
  );
}

const WEEK_ORDINAL = ["첫째", "둘째", "셋째", "넷째", "다섯째"];
const DAY_MS = 86_400_000;

/** 그 주의 목요일이 든 달과 몇째 주인지: 11월 29일~12월 5일은 "12월 첫째 주". */
function weekTitle(start: string) {
  const s = dateParts(start);
  const thursday = new Date(s.y, s.m - 1, s.d + 4);
  const end = new Date(s.y, s.m - 1, s.d + 6);
  const ordinal = WEEK_ORDINAL[Math.ceil(thursday.getDate() / 7) - 1];
  return `${thursday.getMonth() + 1}월 ${ordinal} 주 | ${s.m}월 ${s.d}일 ~ ${end.getMonth() + 1}월 ${end.getDate()}일`;
}

/** 가장 오래된 기록이 든 주까지 몇 주 뒤로 갈 수 있는지. */
function oldestWeekOffset(days: DayStat[], now: number) {
  const oldest = days.reduce<string | null>((min, d) => (d.said > 0 && (!min || d.date < min) ? d.date : min), null);
  if (!oldest) return 0;
  const o = dateParts(oldest);
  const t = new Date(now);
  const thisWeek = new Date(t.getFullYear(), t.getMonth(), t.getDate() - t.getDay()).getTime();
  const thatWeek = new Date(o.y, o.m - 1, o.d - o.weekday).getTime();
  return -Math.max(0, Math.round((thisWeek - thatWeek) / (7 * DAY_MS)));
}

const SWIPE_START_PX = 10;
const SWIPE_TURN_RATIO = 0.25;
const SWIPE_FLICK_SPEED = 0.5;

/** 옆으로 밀어 한 주씩 넘기기(메뉴 밀어 닫기와 같은 기준). 세로로 먼저 움직이면 스크롤로 두고, 옆으로 10px 넘게 밀면 쪽이 손가락을 따라온다.
 * 너비의 25%보다 많이 밀거나 빠르게 튕기고 놓으면 넘긴다(오른쪽으로 밀면 지난주). 넘길 주가 없는 쪽으로는 조금만 따라오다 제자리로 돌아간다.
 * 따라오는 거리는 --swipe-x로 넘겨 CSS(.report-swipe)가 움직인다. */
function useWeekSwipe(ref: React.RefObject<HTMLElement | null>, canPrev: boolean, canNext: boolean, onTurn: (by: -1 | 1) => void) {
  const latest = useRef({ canPrev, canNext, onTurn });
  useEffect(() => { latest.current = { canPrev, canNext, onTurn }; });
  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    let start: { id: number; x: number; y: number; at: number } | null = null;
    let dragging = false;
    const follow = (x: number, settle = false) => {
      el.style.setProperty("--swipe-x", `${x}px`);
      el.toggleAttribute("data-settling", settle);
    };
    const down = (event: PointerEvent) => {
      if (!event.isPrimary || (event.pointerType === "mouse" && event.button !== 0)) return;
      start = { id: event.pointerId, x: event.clientX, y: event.clientY, at: event.timeStamp };
      dragging = false;
    };
    const move = (event: PointerEvent) => {
      if (!start || event.pointerId !== start.id) return;
      const dx = event.clientX - start.x;
      const dy = event.clientY - start.y;
      if (!dragging) {
        if (Math.abs(dy) > SWIPE_START_PX && Math.abs(dy) > Math.abs(dx)) { start = null; return; }
        if (Math.abs(dx) < SWIPE_START_PX) return;
        dragging = true;
        el.toggleAttribute("data-dragging", true);
        // 끄는 동안 손가락이 버튼 위에서 떨어져도 그 버튼이 눌리지 않게 한다.
        try { el.setPointerCapture(event.pointerId); } catch { /* 이미 끝난 포인터 */ }
      }
      const open = dx > 0 ? latest.current.canPrev : latest.current.canNext;
      follow(open ? dx : dx * 0.2);
    };
    const end = (event: PointerEvent) => {
      if (!start || event.pointerId !== start.id) return;
      const from = start;
      start = null;
      if (!dragging) return;
      dragging = false;
      el.toggleAttribute("data-dragging", false);
      const dx = event.clientX - from.x;
      const by = dx > 0 ? -1 : 1;
      const open = by === -1 ? latest.current.canPrev : latest.current.canNext;
      const far = Math.abs(dx) > el.clientWidth * SWIPE_TURN_RATIO || Math.abs(dx) / Math.max(1, event.timeStamp - from.at) > SWIPE_FLICK_SPEED;
      if (event.type === "pointerup" && open && far) {
        follow(0);
        latest.current.onTurn(by);
      } else {
        follow(0, true);
      }
    };
    el.addEventListener("pointerdown", down);
    el.addEventListener("pointermove", move);
    el.addEventListener("pointerup", end);
    el.addEventListener("pointercancel", end);
    return () => {
      el.removeEventListener("pointerdown", down);
      el.removeEventListener("pointermove", move);
      el.removeEventListener("pointerup", end);
      el.removeEventListener("pointercancel", end);
    };
  }, [ref]);
}

function LibraryView({ syncError, who, days, now, choice, skyState, letter, onBack, onTalk = onBack, onPickSky, onChoice }: ReportViewProps) {
  // 표정을 누르면 화면을 바꾸지 않고 표정 고르기 팝업을 띄운다. 닫으면 누른 날짜로 포커스가 돌아간다.
  const [openDate, setOpenDate] = useState<string | null>(null);
  const openDay = openDate ? days.find((d) => d.date === openDate) : undefined;
  // 공용 Dialog는 닫힐 때 포커스를 돌려주지 못해서(화면에서 빠진 뒤에 닫힌다), 누른 날짜로 직접 돌려준다.
  function closeDay() {
    const date = openDate;
    setOpenDate(null);
    requestAnimationFrame(() => document.querySelector<HTMLElement>(`[data-report-date="${date}"]`)?.focus({ preventScroll: true }));
  }

  // 한 주가 한 쪽이다. 위 화살표나 옆으로 밀기로 기록이 있는 지난 주까지 넘기면 표정 줄과 머릿속이 그 주 것으로 바뀐다.
  // from: 새 쪽이 들어오는 방향(-1 왼쪽에서, 1 오른쪽에서, 0 처음 열 때).
  const [page, setPage] = useState({ offset: 0, from: 0 });
  const min = oldestWeekOffset(days, now);
  const offset = Math.max(min, Math.min(0, page.offset));
  const turn = useCallback((by: -1 | 1) => {
    setPage((current) => {
      const next = Math.max(min, Math.min(0, current.offset + by));
      return next === current.offset ? current : { offset: next, from: by };
    });
  }, [min]);
  const scrollRef = useRef<HTMLDivElement>(null);
  useWeekSwipe(scrollRef, offset > min, offset < 0, turn);

  const week = weekCells(days.filter((d) => d.said > 0), now, offset);
  const today = localDate(now);
  // 요즘 내 머릿속: 이번 주 쪽은 오늘까지 7일, 지난 주 쪽은 그 주 7일.
  const words = offset === 0 ? topWords(days, shiftDate(today, -6), today) : topWords(days, week[0].date, week[6].date);
  // 쪽이 바뀌면 세 덩어리를 새로 그려 옆에서 들어오게 한다.
  const from = page.from || undefined;
  return (
    <main className="app-frame report-page report-home motion-safe:animate-fade">
      <div ref={scrollRef} className="report-home-scroll">
        <section className="report-home-top motion-safe:animate-screen-in" aria-labelledby="report-week">
          <header className="report-home-bar">
            {/* 뒤로 버튼은 캐릭터 꾸미기·설정과 같은 공통 버튼(같은 시안 화살표). */}
            <BackButton label="뒤로" onClick={onBack} className="report-home-back" />
            <h1 className="report-home-title">리포트</h1>
          </header>
          {/* 주 넘기기: 가운데에 달력 아이콘과 주 날짜를 두고, 화살표는 바로 양옆에 둔다. 쪽이 넘어가도 이 줄은 자리를 지켜서, 버튼을 이어 눌러도 포커스를 잃지 않는다.
              밀기를 쓸 수 없을 때(키보드·화면 낭독기)도 이 버튼으로 넘긴다. */}
          <div className="report-home-weekrow">
            <Button variant="plain" onClick={() => turn(-1)} disabled={offset <= min} aria-label="지난주" className="report-home-arrow">
              {/* eslint-disable-next-line @next/next/no-img-element -- 시안에서 받은 작은 아이콘 */}
              <img src="/report/week-prev.svg" alt="" width={16} height={16} />
            </Button>
            <p className="report-home-range" aria-live="polite"><Icon name="calendar" size={16} />{weekTitle(week[0].date)}</p>
            <Button variant="plain" onClick={() => turn(1)} disabled={offset >= 0} aria-label="다음 주" className="report-home-arrow" data-side="next">
              {/* eslint-disable-next-line @next/next/no-img-element -- 시안에서 받은 작은 아이콘 */}
              <img src="/report/week-prev.svg" alt="" width={16} height={16} />
            </Button>
          </div>
          <div key={offset} data-from={from} className="report-home-body report-swipe">
            {syncError && <p role="status" className="report-status">{syncError}</p>}
            <WeekStrip week={week} current={offset === 0} empty={!days.some((d) => d.said > 0)} onOpen={setOpenDate} onTalk={onTalk} />
            {choice === null ? (
              <div className="report-consent">
                <div className="min-w-0 flex-1">
                  <p className="report-consent-title">그날의 기분을 AI가 골라 둘까요?</p>
                  {/* 편지 기능을 열 때는 편지도 내가 한 말을 AI로 보내므로 이 문구에 함께 적는다(LETTER_READY). */}
                  <p className="report-consent-text">그날 내가 한 말을 요약해 기분을 기록해요.</p>
                </div>
                <Button variant="plain" onClick={() => onChoice("on")} className="report-consent-button ui-press">동의하기</Button>
              </div>
            ) : (
              <SkyNote choice={choice} skyState={skyState} onChoice={onChoice} className="-mt-3" />
            )}
          </div>
        </section>

        <div className="report-topics-wrap motion-safe:animate-screen-in [animation-delay:50ms]">
          <div key={offset} data-from={from} className="report-swipe">
            <Topics words={words} current={offset === 0} onTalk={onTalk} />
          </div>
        </div>

        <Letter key={offset} from={from} who={who} letter={letter} choice={choice} />
      </div>
      {openDate && openDay && (
        <DayPopup
          key={openDate}
          date={openDate}
          day={openDay}
          today={today}
          choice={choice}
          onClose={closeDay}
          onPickSky={onPickSky}
        />
      )}
    </main>
  );
}

// 주간 표정 위 한마디. 리포트를 열 때마다 하나를 무작위로 보여 준다(바로 전에 본 문구는 피한다).
// 숨 고르기·쉬어 가기 같은 가벼운 말만 둔다. 진단·치료·건강 조언은 넣지 않는다. 첫 문구만 시안의 것이고 나머지는 임시값이다.
const HEADLINES = [
  ["마음이 불편할땐", "숨을 크게 들이쉬어봐요"],
  ["오늘 하루도", "여기까지 오느라 애썼어요"],
  ["잠깐 멈춰서", "어깨에 힘을 빼 봐요"],
  ["천천히 가도", "괜찮은 하루예요"],
  ["생각이 많은 날엔", "창밖을 한 번 바라봐요"],
  ["따뜻한 물 한 잔", "천천히 마셔 봐요"],
  ["하고 싶은 말은", "언제든 들려줘요"],
  ["쉬어 가는 것도", "잘하고 있는 거예요"],
  ["오늘의 나에게", "수고했다고 말해 줘요"],
  ["좋았던 순간 하나", "가만히 떠올려 봐요"],
] as const;
let lastHeadline = -1;
let headlineNow: number | null = null;
/** 리포트가 떠 있는 동안에는 같은 문구를 돌려준다. */
function shownHeadline() {
  if (headlineNow === null) {
    let next = Math.floor(Math.random() * HEADLINES.length);
    if (next === lastHeadline) next = (next + 1) % HEADLINES.length;
    headlineNow = lastHeadline = next;
  }
  return headlineNow;
}
/** 리포트를 닫으면 비워서, 다음에 열 때 새로 고르게 한다. */
function watchHeadline() {
  return () => { headlineNow = null; };
}

/** 주간 표정 줄. 어느 주를 볼지는 화면 전체(LibraryView)가 정한다. */
function WeekStrip({ week, current, empty, onOpen, onTalk }: { week: WeekCell[]; current: boolean; empty: boolean; onOpen: (date: string) => void; onTalk: () => void }) {
  // 주를 넘겨도 바뀌지 않는다. 서버에서 먼저 그린 화면(개발 미리보기)에서는 비워 두었다가 화면이 뜬 뒤에 채운다.
  const headline = useSyncExternalStore(watchHeadline, shownHeadline, () => null);
  // 이야기한 날이 하나도 없는 첫 화면: 빈 동그라미만 있으면 무엇을 하라는 건지 알 수 없어서(사용자 결정, 네 가지 모습 중 1번),
  // 랜덤 헤드라인 대신 안내 문구(임시 문구)를 보여 주고 오늘 칸만 노란 +로 바꿔 대화하러 가는 입구로 쓴다.
  if (empty) {
    return (
      <div className="report-week-block">
        <h2 id="report-week" className="report-home-headline"><span>아직 나눈 이야기가 없어요<br />오늘 한마디 남겨 볼까요?</span></h2>
        <div className="report-strip">
          <ol className="report-strip-days" aria-label="이번 주 표정">
            {week.map((cell) => {
              const label = <span aria-hidden="true" className="report-strip-day" data-today={cell.today || undefined}>{WEEKDAY[cell.weekday]}</span>;
              return (
                <li key={cell.date}>
                  {cell.today ? (
                    <Button variant="plain" onClick={onTalk} aria-label="오늘, 이야기하러 가기" className="report-strip-cell ui-press">
                      <span className="report-strip-mark" data-kind="start">
                        {/* eslint-disable-next-line @next/next/no-img-element -- 시안에서 받은 작은 아이콘 */}
                        <img src="/report/plus.svg" alt="" width={9} height={9} />
                      </span>
                      {label}
                    </Button>
                  ) : (
                    <span role="img" aria-label={`${WEEKDAY_FULL[cell.weekday]}, ${cell.future ? "아직 오지 않은 날" : "이야기하지 않은 날"}`} className="report-strip-cell"><span className="report-strip-mark" />{label}</span>
                  )}
                </li>
              );
            })}
          </ol>
        </div>
      </div>
    );
  }
  const title = (
    <h2 id="report-week" className="report-home-headline">
      {headline !== null && <span className="motion-safe:animate-fade">{HEADLINES[headline][0]}<br />{HEADLINES[headline][1]}</span>}
    </h2>
  );
  return (
    <div className="report-week-block">
    {title}
    <div className="report-strip">
      <ol className="report-strip-days" aria-label={current ? "이번 주 표정" : "그 주의 표정"}>
        {week.map((cell) => {
          const { m, d } = dateParts(cell.date);
          const name = `${m}월 ${d}일 ${WEEKDAY_FULL[cell.weekday]}${cell.today ? ", 오늘" : ""}`;
          const sky = cell.day && !cell.day.crisis ? effectiveSky(cell.day) : undefined;
          const label = <span aria-hidden="true" className="report-strip-day" data-today={cell.today || undefined}>{WEEKDAY[cell.weekday]}</span>;
          // +는 눌러서 표정을 고를 수 있는 날(이야기했지만 표정이 없는 날)에만 둔다. 이야기하지 않은 날·오지 않은 날은 누를 수 없어서 빈 동그라미다.
          const mark = cell.day?.crisis ? <span className="report-strip-mark" data-kind="crisis">109</span>
            : sky ? <MoodFace id={sky} size={28} />
            : cell.day ? (
              <span className="report-strip-mark">
                {/* eslint-disable-next-line @next/next/no-img-element -- 시안에서 받은 작은 아이콘 */}
                <img src="/report/plus.svg" alt="" width={9} height={9} />
              </span>
            )
            : <span className="report-strip-mark" />;
          if (!cell.day) {
            return (
              <li key={cell.date}>
                <span role="img" aria-label={`${name}, ${cell.future ? "아직 오지 않은 날" : "이야기하지 않은 날"}`} className="report-strip-cell">{mark}{label}</span>
              </li>
            );
          }
          const state = cell.day.crisis ? "109 안내가 있었던 날" : sky ? `${skyLabel(sky)}, ${!cell.day.mine ? "AI가 고른 표정" : cell.day.ai && cell.day.ai !== "none" ? "내가 고친 표정" : "내가 고른 표정"}` : "표정을 아직 고르지 않음, 눌러서 고를 수 있어요";
          return (
            <li key={cell.date}>
              <Button variant="plain" data-report-date={cell.date} onClick={() => onOpen(cell.date)} aria-current={cell.today ? "date" : undefined} aria-label={`${name}, ${state}`} className="report-strip-cell ui-press">
                {mark}{label}
              </Button>
            </li>
          );
        })}
      </ol>
    </div>
    </div>
  );
}

// 주제 방울: 많이 한 말 순서대로 큰 방울부터 시안의 자리에 놓는다.
// 주제 방울: 많이 한 말 순서대로 큰 방울부터 시안의 자리에 놓는다. 시안처럼 서로 조금씩 겹치고(z: 큰 방울이 위), 숫자 배지는 어느 방울에도 가리지 않게 맨 위 층에 따로 둔다.
// float: 떠다니는 거리(px)와 한 번 오가는 시간(초). 큰 방울일수록 느리고 조금만 움직인다.
const BUBBLES = [
  { src: "/report/bubble-1.svg", size: 133, x: 86, y: 0, z: 4, text: 20, badge: { x: 176, y: 0, turn: 15 }, float: { x: 2, y: 3, s: 5.2 } },
  { src: "/report/bubble-2.svg", size: 88, x: 0, y: 43, z: 3, text: 16, badge: { x: 0, y: 44, turn: -15 }, float: { x: -3, y: 5, s: 4.3 } },
  { src: "/report/bubble-3.svg", size: 75, x: 195, y: 94, z: 1, text: 16, badge: { x: 253, y: 112, turn: 15 }, float: { x: 3, y: -4, s: 3.8 } },
  { src: "/report/bubble-4.svg", size: 56, x: 253, y: 59, z: 2, text: 14, badge: { x: 250, y: 52, turn: 15 }, float: { x: -2, y: 5, s: 3.3 } },
];
// 기록이 없을 때 흐리게 깔아 두는 예시 방울(읽히지 않게 숨긴다).
const SAMPLE_TOPICS = [{ word: "다이어트", count: 16 }, { word: "회사", count: 8 }, { word: "결혼", count: 3 }, { word: "하이", count: 2 }];

/** 요즘 내 머릿속: 최근 7일(지난 주 쪽은 그 주)에 자주 한 말을 방울로. 단어만 세고 AI에 보내지 않는다.
 * 방울은 차례로 부풀어 오른 뒤 천천히 떠다닌다. 누르는 동작은 없다. */
function Topics({ words, current, onTalk }: { words: { word: string; count: number }[]; current: boolean; onTalk: () => void }) {
  const empty = words.length === 0;
  const list = empty ? SAMPLE_TOPICS : words.slice(0, BUBBLES.length);
  return (
    <section className="report-topics" aria-labelledby="report-topics">
      <h3 id="report-topics" className="report-topics-title">요즘 내 머릿속</h3>
      <p className="report-topics-text">
        {empty ? (current ? "아직 집계된 데이터가 없어요. 편하게 이야기 해봐요." : "이 주에는 집계된 데이터가 없어요.")
          : current ? "최근 7일 동안 가장 많이 대화한 주제에요" : "이 주에 가장 많이 대화한 주제에요"}
      </p>
      <div className="report-bubbles" data-empty={empty || undefined} aria-hidden={empty || undefined}>
        <ul className="report-bubbles-stage">
          {list.map((topic, i) => {
            const b = BUBBLES[i];
            return (
              <li
                key={topic.word}
                className="report-bubble-item"
                aria-label={empty ? undefined : `${topic.word} ${topic.count}번`}
                style={{ left: b.x, top: b.y, width: b.size, height: b.size, zIndex: b.z, "--i": i, "--fx": `${b.float.x}px`, "--fy": `${b.float.y}px`, "--fs": `${b.float.s}s` } as React.CSSProperties}
              >
                <span className="report-bubble" style={{ backgroundImage: `url(${b.src})`, fontSize: b.text }}>
                  <span aria-hidden="true">{topic.word}</span>
                </span>
              </li>
            );
          })}
          {/* 숫자 배지 층: 방울과 같은 자리·같은 움직임으로 함께 떠다니되, 모든 방울보다 위에 그려서 옆 방울에 가리지 않는다. */}
          {list.map((topic, i) => {
            const b = BUBBLES[i];
            return (
              <li
                key={`count-${topic.word}`}
                aria-hidden="true"
                className="report-bubble-item report-bubble-top"
                style={{ left: b.x, top: b.y, width: b.size, height: b.size, "--i": i, "--fx": `${b.float.x}px`, "--fy": `${b.float.y}px`, "--fs": `${b.float.s}s` } as React.CSSProperties}
              >
                <span className="report-bubble-count" style={{ left: b.badge.x - b.x + 2.25, top: b.badge.y - b.y + 2.25, rotate: `${b.badge.turn}deg` }}>{topic.count}</span>
              </li>
            );
          })}
        </ul>
      </div>
      {empty && current && <Button variant="plain" onClick={onTalk} className="report-topics-cta ui-press">내 머릿속 들여다보기</Button>}
    </section>
  );
}

// 편지 기능이 준비 중일 때 보여 주는 예시 편지(임시 문구). 실제 사용자의 이야기가 아니라서 "예시"라고 함께 적는다.
const SAMPLE_LETTER = "이번 주엔 회의 얘기가 많더라. 기획안이 밀린 날에도 끝까지 얘기해 줘서 고마워. 주말엔 산책이나 한 번 다녀와.";

/** 편지 봉투. 시안처럼 늘 열린 모습이고 움직이지 않는다(닫아 두었다가 눌러 여는 동작과 올라오는 모션은 넣었다가 뺐다, 사용자 요청).
 * 지금은 편지 기능이 준비 중이라 예시 편지와 "준비 중" 안내를 보여 준다(lib/report-letter.ts의 LETTER_READY).
 * 기능을 열면: 편지는 AI가 쓴 글이라 그 사실을 함께 적고, 동의 전·꺼 둠·이야기가 적음·실패는 안내 한 줄로 대신한다. */
function Letter({ who, letter, choice, from }: { who: Who; letter?: LetterView; choice: "on" | "off" | null; from?: number }) {
  // 편지 기능이 준비 중이면(letter를 넘기지 않음) 어떤 기능인지 알리는 예시 편지와 작은 안내만 보여 준다.
  const sample = letter === undefined;
  // 힘든 이야기가 있던 주는 받아 둔 편지가 있어도 보여 주지 않고 109를 먼저 보여 준다.
  const crisis = Boolean(letter?.crisis);
  const text = crisis ? undefined : letter?.text;
  const writing = !crisis && !text && letter?.state === "writing";
  const message = sample ? SAMPLE_LETTER
    : text ? text
    : writing ? "편지를 쓰고 있어요…"
    : crisis ? "이번 주에는 편지를 쓰지 않았어요. 힘든 이야기가 있었던 날이 있어서예요."
    : choice === null ? `위에서 동의하면 ${josa(who.name, "이", "가")} 지난 7일 동안 내가 한 말을 읽고 편지를 남겨요.`
    : choice === "off" ? "AI로 고르기를 꺼 두어서 편지를 쓰지 않아요."
    : letter?.state === "failed" ? "편지를 쓰지 못했어요. 나중에 다시 써 둘게요."
    : "이야기가 조금 더 쌓이면 편지를 남겨 둘게요.";
  return (
    <section className="report-letter report-swipe" aria-labelledby="report-letter" data-from={from}>
      {/* eslint-disable-next-line @next/next/no-img-element -- 봉투 뒷면 */}
      <img className="report-letter-back" src="/report/envelope-back.svg" alt="" />
      <div className="report-letter-paper">
        <h3 id="report-letter" className="report-letter-title">
          <span className="report-letter-paw" aria-hidden="true">
            {/* eslint-disable-next-line @next/next/no-img-element -- 시안에서 받은 작은 아이콘 */}
            <img src="/report/paw.svg" alt="" width={20.3659} height={18} />
          </span>
          {josa(who.name, "이", "가")} 남긴 편지
          {sample && <span className="report-letter-tag">예시</span>}
        </h3>
        <p className="report-letter-text" role={writing ? "status" : undefined}>{message}</p>
        {sample && <p className="report-letter-note">편지 기능은 준비 중이에요. 위 글은 예시이며, 준비되면 한 주 동안 나눈 이야기를 읽고 {josa(who.name, "이", "가")} 편지를 남겨요.</p>}
        {text && <p className="report-letter-note">AI가 쓴 편지 · 진단이 아니에요</p>}
        {crisis && <Crisis109 className="mt-3" />}
      </div>
      {/* eslint-disable-next-line @next/next/no-img-element -- 봉투 날개 */}
      <img className="report-letter-flaps" src="/report/envelope-flaps.svg" alt="" />
      {/* eslint-disable-next-line @next/next/no-img-element -- 봉투 앞면 */}
      <img className="report-letter-front" src="/report/envelope-front.svg" alt="" />
      {/* eslint-disable-next-line @next/next/no-img-element -- 아래로 흐려지는 띠 */}
      <img className="report-letter-fade" src="/report/envelope-fade.png" alt="" />
    </section>
  );
}

/** 표정 아래 한 줄: 고르는 중·실패, 꺼 두었을 때 다시 켜기. 동의한 뒤 평소에는 아무것도 두지 않는다(2026-12-01 사용자 요청).
 * "AI가 … 골랐어요 · 진단이 아니에요" 안내는 표정을 누르면 뜨는 팝업에 있다. */
function SkyNote({ choice, skyState, onChoice, className = "" }: { choice: "on" | "off" | null; skyState: "idle" | "picking" | "failed"; onChoice: (choice: "on" | "off") => void; className?: string }) {
  if (choice === "off") {
    return <p className={`report-fine ${className}`}>날짜를 눌러 직접 고를 수 있어요 · <Button variant="plain" onClick={() => onChoice("on")} className="report-link ui-press">AI로 고르기 켜기</Button></p>;
  }
  if (skyState === "idle") return null;
  return <p role="status" className={`report-fine ${className}`}>{skyState === "picking" ? "표정을 고르는 중…" : "표정을 다 고르지 못했어요"}</p>;
}

/** 표정을 누르면 뜨는 작은 팝업(가운데 Dialog): 그날 표정을 보고 바로 바꾼다. 위기 표현이 있던 날은 표정 대신 109를 보여 준다.
 * 지금 저장된 표정에는 "현재"를 붙인다. 고른 타일과 버튼은 이 화면 시안(993:66)의 노란 버튼·검정 버튼 모양을 따른다.
 * 그날 숫자(내가 한 말·대화 시작)와 "AI예요" 꼬리말은 뺐다(사용자 요청). AI가 골랐다는 것과 진단이 아니라는 안내는 한 줄로 남긴다. */
function DayPopup({ date, day, today, choice, onClose, onPickSky }: {
  date: string; day: DayStat; today: string; choice: "on" | "off" | null;
  onClose: () => void; onPickSky: (date: string, sky: SkyId | undefined) => void;
}) {
  const sky = effectiveSky(day);
  const [picked, setPicked] = useState<SkyId | undefined>(sky);
  const name = useId();
  const { m, d, weekday } = dateParts(date);
  const title = `${m}월 ${d}일 ${WEEKDAY_FULL[weekday]}`;
  const ai = day.ai && day.ai !== "none" ? day.ai : undefined;
  // AI가 고른 표정을 바꿨으면 "고친", AI가 고르기 전에 내가 먼저 골랐으면 "고른"이다.
  const note = sky ? (day.mine ? (ai ? "내가 고친 표정이에요" : "내가 고른 표정이에요") : "AI가 그날 내가 한 말을 보고 골랐어요 · 진단이 아니에요")
    : date >= today && choice === "on" ? "하루가 지나면 AI가 골라 둬요 · 진단이 아니에요"
    : day.ai === "none" ? "고르기 애매해서 비워 뒀어요 · 직접 골라도 돼요"
    : "아직 표정이 없어요 · 직접 골라도 돼요";
  return (
    <Dialog label={`${title}의 표정`} onClose={onClose}>
      <div className="report-pick-head">
        <h2 className="report-pick-title">{title}</h2>
        <Button variant="plain" onClick={onClose} aria-label="닫기" className="report-pick-close ui-press">
          <Icon name="close" size={18} />
        </Button>
      </div>
      {day.crisis ? (
        <>
          <Crisis109 className="mt-3 w-full" />
          <p className="report-fine mt-3">이날은 힘든 이야기가 있어서 표정을 고르지 않았어요. 대화 내용도 AI에 보내지 않았어요.</p>
        </>
      ) : (
        <>
          <p className="report-fine mt-1">{note}</p>
          <fieldset className="mt-3">
            <legend className="sr-only">표정 고르기</legend>
            <div className="report-pick-grid">
              {SKY_IDS.map((id, i) => (
                <label key={id} className="report-pick-tile ui-press">
                  <input
                    type="radio"
                    name={name}
                    value={id}
                    checked={picked === id}
                    onChange={() => setPicked(id)}
                    className="sr-only"
                    data-dialog-initial-focus={(sky ? sky === id : i === 0) || undefined}
                  />
                  <MoodFace id={id} size={32} />
                  <span>{skyLabel(id)}</span>
                  {sky === id && <span className="report-pick-now">현재</span>}
                </label>
              ))}
            </div>
          </fieldset>
          <div className="report-pick-actions">
            <Button variant="plain" onClick={() => { onPickSky(date, picked); onClose(); }} disabled={!picked || picked === sky} className="report-pick-cta ui-press">{sky ? "이 표정으로 바꾸기" : "이 표정으로 정하기"}</Button>
            {day.mine && <Button variant="plain" onClick={() => { onPickSky(date, undefined); onClose(); }} className="report-pick-undo ui-press">{ai ? "AI가 고른 표정으로 되돌리기" : "고른 표정 지우기"}</Button>}
          </div>
        </>
      )}
    </Dialog>
  );
}

/** 인사이트·라이브러리: 열 때 원문을 날짜별 숫자로 옮기고, 허락했으면 지난 날 하늘을 한 번에 골라 두고 이번 주 편지를 받아 둔다. */
export default function Report({ syncError, mode, who, nickname, onBack, onTalk, accessToken, onSeed, onDecorate }: { syncError?: string; mode: ReportMode; who: Who; nickname?: string; onBack: () => void; onTalk?: () => void; accessToken: () => Promise<string>; onSeed?: (opener: string) => void; onDecorate?: () => void }) {
  const [now] = useState(() => Date.now());
  const [sessions] = useState<Session[]>(() => loadLog());
  const [days, setDays] = useState<DayStat[]>(() => syncReport(loadStoredSessions(), Date.now(), [who.name]));
  const [choice, setChoice] = useState(() => loadSkyChoice());
  const [skyState, setSkyState] = useState<"idle" | "picking" | "failed">("idle");
  const [storedLetter, setStoredLetter] = useState<StoredLetter | null>(() => loadLetter());
  const [letterState, setLetterState] = useState<"idle" | "writing" | "failed">("idle");
  const tokenRef = useRef(accessToken);
  const nicknameRef = useRef(nickname);
  useEffect(() => { nicknameRef.current = nickname; }, [nickname]);
  useEffect(() => {
    const update = () => { setDays(loadReport()); setChoice(loadSkyChoice()); };
    window.addEventListener(ACTIVITY_CHANGED, update);
    return () => window.removeEventListener(ACTIVITY_CHANGED, update);
  }, []);
  useEffect(() => { tokenRef.current = accessToken; }, [accessToken]);

  useEffect(() => {
    if (choice !== "on") return;
    const pending = pendingSkyDays(loadReport(), sessions, now);
    if (!pending.length) return;
    const controller = new AbortController();
    const asked = pending.map((p) => p.date);
    // Strict Mode가 효과를 두 번 실행해도 요청은 한 번만 나가게, 실제 요청은 다음 틱에 시작한다.
    const timer = window.setTimeout(async () => {
      setSkyState("picking");
      try {
        const results = await requestReportSky(pending, controller.signal, await tokenRef.current());
        const next = applySkyResults(loadReport(), asked, results, Date.now());
        saveReport(next);
        setDays(next);
        setSkyState(results.length === asked.length ? "idle" : "failed");
      } catch {
        if (controller.signal.aborted) return;
        // 실패한 날은 몇 시간 뒤에 다시 물어본다(실패한 요청도 할당량을 쓴다). 429의 Retry-After보다 길게 쉰다.
        const next = applySkyResults(loadReport(), asked, [], Date.now());
        saveReport(next);
        setDays(next);
        setSkyState("failed");
      }
    }, 0);
    return () => { window.clearTimeout(timer); controller.abort(); };
  }, [choice, sessions, now]);

  // 편지(준비 중, LETTER_READY가 꺼져 있으면 요청하지 않는다): 표정 고르기에 동의한 사람만, 주마다 한 통. 지난 7일 동안 내가 한 말을 AI로 한 번 더 보낸다(lib/report-letter.ts).
  useEffect(() => {
    if (!LETTER_READY || mode !== "library" || choice !== "on") return;
    const plan = letterPlan(loadLetter(), loadReport(), sessions, now);
    if (plan.kind !== "ask") return;
    const controller = new AbortController();
    // 표정 고르기와 같이, Strict Mode에서도 요청이 한 번만 나가게 다음 틱에 시작한다.
    const timer = window.setTimeout(async () => {
      setLetterState("writing");
      let result: Awaited<ReturnType<typeof requestReportLetter>> | null = null;
      try {
        result = await requestReportLetter(plan.days, nicknameRef.current, controller.signal, await tokenRef.current());
      } catch {
        if (controller.signal.aborted) return;
      }
      const next = letterAfter(loadLetter(), result, Date.now());
      saveLetter(next);
      setStoredLetter(next);
      setLetterState(result ? "idle" : "failed");
    }, 0);
    return () => { window.clearTimeout(timer); controller.abort(); };
  }, [mode, choice, sessions, now]);

  const thisWeek = storedLetter?.week === letterWeek(now) ? storedLetter : null;
  // 준비 중에는 넘기지 않아서 화면이 예시 편지를 보여 준다.
  const letter: LetterView | undefined = !LETTER_READY ? undefined
    : letterPlan(thisWeek, days, sessions, now).kind === "crisis" ? { crisis: true }
    : thisWeek?.text ? { text: thisWeek.text }
    : letterState === "idle" ? {} : { state: letterState };

  return (
    <ReportView
      syncError={syncError}
      mode={mode}
      onSeed={onSeed}
      onDecorate={onDecorate}
      who={who}
      days={days}
      sessions={sessions}
      now={now}
      choice={choice}
      skyState={skyState}
      letter={letter}
      onBack={onBack}
      onTalk={onTalk}
      onChoice={(next) => { saveSkyChoice(next); setChoice(next); }}
      onPickSky={(date, sky) => {
        const next = setMySky(loadReport(), date, sky);
        saveReport(next);
        setDays(next);
      }}
    />
  );
}
