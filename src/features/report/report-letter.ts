// 리포트의 편지: 지난 7일 동안 내가 한 말을 AI로 한 번 더 보내 받은 짧은 편지를 이 기기에 주마다 한 통 둔다.
// 표정 고르기에 동의한 사람만 보낸다(Report.tsx). 위기 표현이 있던 주는 보내지 않고 편지도 쓰지 않는다. 서버에는 저장하지 않는다.
// 지금은 준비 중이라 아래 LETTER_READY로 꺼 두었다.
import { apiUrl } from "../../lib/api-url.ts";
import { hasCrisisSignal } from "../chat/crisis.ts";
import { accountKey } from "../../lib/local-scope.ts";
import type { Session } from "../../lib/log.ts";
import { type DayStat, dayMessages, localDate } from "../../lib/report.ts";

/**
 * 편지 기능을 열었는지. 지금은 준비 중이라 꺼 둔다(2026-12-01 사용자 결정): 화면은 예시 편지와 "준비 중" 안내만 보여 주고,
 * 앱은 편지를 요청하지 않으며 /api/report-letter도 404로 닫혀 있다. 열 때는 이 값만 true로 바꾼다(동의 문구에 편지를 다시 적는다, Report.tsx).
 */
export const LETTER_READY: boolean = false;

const KEY = "here.report-letter.v1";
const RETRY_MS = 6 * 60 * 60 * 1000;
/** 한 주에 AI에 물어보는 횟수. 쓸 말이 없거나 실패가 이어질 때 한도를 계속 쓰지 않게 한다. */
const MAX_TRIES = 3;
const LETTER_DAYS = 7;
const MAX_DAY_CHARS = 2_000;
const MAX_LETTER_CHARS = 200;

/** week: 그 주 일요일 날짜. text: 받은 편지. crisis: 힘든 이야기가 있어 쓰지 않은 주. tried·tries: 마지막으로 물어본 시각과 횟수. */
export type StoredLetter = { week: string; text?: string; crisis?: boolean; tried?: number; tries?: number };

const date = (value: string, by: number) => {
  const [y, m, d] = value.split("-").map(Number);
  return localDate(new Date(y, m - 1, d + by).getTime());
};

/** 오늘이 든 주의 일요일. 편지는 주마다 한 통이다. */
export function letterWeek(now = Date.now()) {
  return date(localDate(now), -new Date(now).getDay());
}

function isStoredLetter(value: unknown): value is StoredLetter {
  if (typeof value !== "object" || value === null) return false;
  const l = value as Record<string, unknown>;
  return typeof l.week === "string" && /^\d{4}-\d{2}-\d{2}$/.test(l.week)
    && (l.text === undefined || (typeof l.text === "string" && l.text.length > 0 && l.text.length <= MAX_LETTER_CHARS))
    && (l.crisis === undefined || typeof l.crisis === "boolean")
    && (l.tried === undefined || typeof l.tried === "number")
    && (l.tries === undefined || typeof l.tries === "number");
}

export function loadLetter(): StoredLetter | null {
  const key = accountKey(KEY);
  if (!key) return null;
  try {
    const value: unknown = JSON.parse(localStorage.getItem(key) ?? "null");
    return isStoredLetter(value) ? value : null;
  } catch {
    return null;
  }
}

export function saveLetter(letter: StoredLetter) {
  const key = accountKey(KEY);
  if (!key) return;
  try {
    localStorage.setItem(key, JSON.stringify(letter));
  } catch {}
}

export function clearLetter() {
  const key = accountKey(KEY);
  if (!key) return;
  try {
    localStorage.removeItem(key);
  } catch {}
}

export type LetterPlan =
  | { kind: "done" } // 이번 주 편지가 이미 있다
  | { kind: "wait" } // 방금 물어봤거나 이번 주에 물어볼 만큼 물어봤다
  | { kind: "crisis" } // 힘든 이야기가 있던 주: 보내지 않는다
  | { kind: "short" } // 편지를 쓸 만큼 이야기가 없다
  | { kind: "ask"; days: { date: string; text: string }[] };

/** 이번 주 편지를 AI에 물어볼지 정한다. 오늘까지 7일 동안 내가 한 말만, 날마다 최근 2,000자까지 보낸다. */
export function letterPlan(stored: StoredLetter | null, days: DayStat[], sessions: Session[], now = Date.now()): LetterPlan {
  const week = letterWeek(now);
  const current = stored?.week === week ? stored : null;
  const today = localDate(now);
  const first = date(today, 1 - LETTER_DAYS);
  // 편지를 받은 뒤에 힘든 이야기가 나온 주도 편지 대신 109를 보여 주도록, 위기 확인을 먼저 한다.
  if (current?.crisis || days.some((d) => d.crisis && d.date >= first && d.date <= today)) return { kind: "crisis" };
  const ask: { date: string; text: string }[] = [];
  let said = 0;
  for (let i = 0; i < LETTER_DAYS; i++) {
    const day = date(first, i);
    const texts = dayMessages(sessions, day).filter((m) => m.role === "user").map((m) => m.content.trim()).filter(Boolean);
    if (texts.some(hasCrisisSignal)) return { kind: "crisis" };
    if (current?.text || !texts.length) continue;
    said += texts.length;
    ask.push({ date: day, text: texts.join("\n").slice(-MAX_DAY_CHARS) });
  }
  if (current?.text) return { kind: "done" };
  const chars = ask.reduce((sum, d) => sum + d.text.length, 0);
  if (!ask.length || (said < 2 && chars < 20)) return { kind: "short" };
  if ((current?.tries ?? 0) >= MAX_TRIES || (current?.tried !== undefined && now - current.tried < RETRY_MS)) return { kind: "wait" };
  return { kind: "ask", days: ask };
}

/** 물어본 결과를 이번 주 기록으로 바꾼다. result가 없으면 실패한 요청이다(실패한 요청도 할당량을 쓴다). */
export function letterAfter(stored: StoredLetter | null, result: { letter: string | null; crisis: boolean } | null, now = Date.now()): StoredLetter {
  const week = letterWeek(now);
  const tries = (stored?.week === week ? stored.tries ?? 0 : 0) + 1;
  if (result?.crisis) return { week, crisis: true, tried: now, tries };
  if (result?.letter) return { week, text: result.letter.slice(0, MAX_LETTER_CHARS), tried: now, tries };
  return { week, tried: now, tries };
}

export class ReportLetterError extends Error {
  readonly status: number;

  constructor(message: string, status = 0) {
    super(message);
    this.name = "ReportLetterError";
    this.status = status;
  }
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

/** 같은 출처의 /api/report-letter로 날짜와 내 말, (있으면) 불러 달라고 한 이름만 보낸다. */
export async function requestReportLetter(days: { date: string; text: string }[], nickname?: string, signal?: AbortSignal, accessToken?: string): Promise<{ letter: string | null; crisis: boolean }> {
  let response: Response;
  try {
    response = await fetch(apiUrl("/api/report-letter"), {
      method: "POST",
      credentials: "same-origin",
      headers: { "Content-Type": "application/json", ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}) },
      body: JSON.stringify({ days, ...(nickname ? { nickname } : {}) }),
      signal,
    });
  } catch (error) {
    if (signal?.aborted || (error instanceof Error && error.name === "AbortError")) throw error;
    throw new ReportLetterError("편지를 쓰지 못했어요.");
  }
  let payload: unknown;
  try {
    payload = await response.json();
  } catch (error) {
    if (signal?.aborted || (error instanceof Error && error.name === "AbortError")) throw error;
    payload = null;
  }
  if (!response.ok) {
    throw new ReportLetterError(isRecord(payload) && typeof payload.error === "string" ? payload.error.slice(0, 300) : "편지를 쓰지 못했어요.", response.status);
  }
  if (!isRecord(payload) || typeof payload.crisis !== "boolean" || (payload.letter !== null && typeof payload.letter !== "string")) {
    throw new ReportLetterError("편지를 확인하지 못했어요.", response.status);
  }
  if (payload.crisis) return { letter: null, crisis: true };
  const letter = typeof payload.letter === "string" ? payload.letter.trim() : "";
  return { letter: letter && letter.length <= MAX_LETTER_CHARS ? letter : null, crisis: false };
}
