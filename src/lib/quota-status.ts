// 글은 한국 날짜별 정상 답변 + 진행 중 예약을 반영한다. 조회는 차감하지 않는다.
// 음성은 DB가 관측한 연결 시간(초)을 사용한다.

export type QuotaCount = { limit: number; used: number; reserved?: number };
export type VoiceUsage = { call_limit_seconds: number; active_call: boolean; day: { limit_seconds: number; used_seconds: number; reset_at: number }; month: { limit_seconds: number; used_seconds: number; reset_at: number } };
export type QuotaStatus = { chat: QuotaCount; realtime: QuotaCount; resetAt: number; voice?: VoiceUsage };

const isCount = (value: unknown): value is QuotaCount => {
  if (!value || typeof value !== "object") return false;
  const { limit, used, reserved } = value as Record<string, unknown>;
  return Number.isSafeInteger(limit) && Number.isSafeInteger(used) && (limit as number) > 0 && (used as number) >= 0
    && (reserved === undefined || (Number.isSafeInteger(reserved) && (reserved as number) >= 0));
};

/** api_quota_status()의 응답을 확인한다. 모양이 다르면 null로 두고 화면에서 감춘다. */
export function parseQuotaStatus(data: unknown): QuotaStatus | null {
  if (!data || typeof data !== "object") return null;
  const { chat, realtime, reset_at, voice } = data as Record<string, unknown>;
  if (!isCount(chat) || !isCount(realtime) || !Number.isSafeInteger(reset_at) || (reset_at as number) <= 0) return null;
  if (voice !== undefined && !parseVoiceUsage(voice)) return null;
  return { ...(voice ? { voice: voice as VoiceUsage } : {}), chat: { limit: chat.limit, used: chat.used, ...(chat.reserved === undefined ? {} : { reserved: chat.reserved }) }, realtime: { limit: realtime.limit, used: realtime.used }, resetAt: reset_at as number };
}

export type QuotaSummary = { chatLeft: number; voiceLeft: number; ratio: number; state: "ok" | "low" | "out" };

/** 메뉴에 표시하는 글 대화 횟수와 같은 기준으로 막대·부족 상태를 계산한다. */
export function quotaSummary(status: QuotaStatus): QuotaSummary {
  const left = (count: QuotaCount) => Math.max(0, count.limit - count.used - (count.reserved ?? 0));
  const chatLeft = left(status.chat);
  const voiceLeft = left(status.realtime);
  const ratio = chatLeft / status.chat.limit;
  const state = chatLeft === 0 ? "out" : ratio < 0.2 ? "low" : "ok";
  return { chatLeft, voiceLeft, ratio, state };
}

export async function requestQuotaStatus(token: string, signal?: AbortSignal): Promise<QuotaStatus | null> {
  const response = await fetch("/api/quota", { headers: { Authorization: `Bearer ${token}` }, cache: "no-store", signal });
  if (!response.ok) return null;
  return parseQuotaStatus(await response.json());
}


export function parseVoiceUsage(data: unknown): VoiceUsage | null {
 if (!data || typeof data !== 'object') return null;
 const v=data as VoiceUsage;
 if(v.call_limit_seconds!==300 || typeof v.active_call!=='boolean')return null;
 for(const [period,limit] of [[v.day,600],[v.month,1800]] as const) {
  if(!period || period.limit_seconds!==limit || !Number.isFinite(period.used_seconds) || period.used_seconds<0 || !Number.isFinite(period.reset_at) || period.reset_at<=0)return null;
 }
 return v;
}
export function voiceTimeLeft(period: VoiceUsage['day']): string {
 const seconds=Math.max(0,Math.floor(period.limit_seconds-period.used_seconds));
 return `${Math.floor(seconds/60)}분 ${seconds%60}초`;
}

/** 메뉴에 짧게 적는 남은 음성 시간. 1분 이상이면 분만(내림), 1분 미만이면 초만 적는다. */
export function voiceShort(seconds: number): string {
  const left = Math.max(0, Math.floor(seconds));
  return left >= 60 ? `${Math.floor(left / 60)}분` : left > 0 ? `${left}초` : "0분";
}

export type VoiceLeft = { seconds: number; monthSeconds: number; ratio: number; state: QuotaSummary["state"]; byMonth: boolean };

/** 지금 쓸 수 있는 음성 시간. 오늘 남은 시간과 이번 달 남은 시간 중 적은 쪽이다(달 한도가 먼저 닳으면 byMonth).
 * 막대·부족 상태는 글 대화와 같은 기준(하루 한도의 20% 미만이면 low, 0이면 out)으로 계산한다. */
export function voiceLeft(voice: VoiceUsage): VoiceLeft {
  const left = (period: VoiceUsage["day"]) => Math.max(0, Math.floor(period.limit_seconds - period.used_seconds));
  const day = left(voice.day);
  const monthSeconds = left(voice.month);
  const seconds = Math.min(day, monthSeconds);
  const ratio = seconds / voice.day.limit_seconds;
  return { seconds, monthSeconds, ratio, state: seconds === 0 ? "out" : ratio < 0.2 ? "low" : "ok", byMonth: monthSeconds < day };
}

export type QuotaTotal = { ratio: number; percent: number; state: QuotaSummary["state"] };

/** 메뉴의 막대 하나에 쓰는 "오늘 남은 대화" 비율. 글 대화와 음성 대화의 남은 비율을 같은 무게로 평균한다
 * (음성 정보가 없으면 글만). 둘 다 다 썼을 때만 0%, 둘 다 그대로일 때만 100%로 적는다. */
export function quotaTotal(status: QuotaStatus): QuotaTotal {
  const chat = quotaSummary(status).ratio;
  const ratio = status.voice ? (chat + Math.min(1, voiceLeft(status.voice).ratio)) / 2 : chat;
  const percent = ratio <= 0 ? 0 : ratio >= 1 ? 100 : Math.min(99, Math.max(1, Math.round(ratio * 100)));
  return { ratio, percent, state: ratio <= 0 ? "out" : ratio < 0.2 ? "low" : "ok" };
}
