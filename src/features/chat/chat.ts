import { apiUrl } from "../../lib/api-url.ts";
import { chatRequestContext } from "./chat-request-context.ts";
import type { Msg } from "../../lib/log.ts";
import type { StyleId } from "../../lib/onboarding.ts";

/** 캐릭터 이름과, 사용자가 불러 달라고 한 이름·고른 대화 방식. 서버가 다시 걸러 지시문에 넣는다. */
export type ChatPersona = { name: string; nickname?: string; style?: StyleId };

export type ChatReply = {
  assistantAt?: number;
  reply: string;
  crisis: boolean;
  suggest: boolean;
};

export class ChatRequestError extends Error {
  readonly crisis: boolean;
  readonly suggest: boolean;

  constructor(message: string, crisis = false, suggest = false) {
    super(message);
    this.name = "ChatRequestError";
    this.crisis = crisis;
    this.suggest = suggest;
  }
}

const REQUEST_ERROR = "대화를 이어가지 못했어요. 잠시 후 다시 시도해 주세요.";
const RESPONSE_ERROR = "답변을 확인하지 못했어요. 다시 시도해 주세요.";

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isAborted(error: unknown, signal?: AbortSignal): boolean {
  return signal?.aborted === true || (error instanceof Error && error.name === "AbortError");
}

export async function requestChat(
  messages: Msg[],
  persona: ChatPersona,
  signal?: AbortSignal,
  accessToken?: string,
  history?: { batchId: string; userMessageId: string; assistantMessageId: string; userAt: number; assistantAt: number },
): Promise<ChatReply> {
  let response: Response;
  try {
    response = await fetch(apiUrl("/api/chat"), {
      method: "POST",
      credentials: "same-origin",
      headers: { "Content-Type": "application/json", "X-Here-History": "v2", ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}) },
      // 메시지 시각 같은 기기 전용 정보는 빼고 role·content만 보낸다. 이름·대화 방식은 지시문에만 쓰인다.
      body: JSON.stringify({
        ...chatRequestContext(messages, history?.userAt),
        name: persona.name,
        ...(history ? { history } : {}),
        ...(persona.nickname?.trim() ? { nickname: persona.nickname.trim() } : {}),
        ...(persona.style ? { style: persona.style } : {}),
      }),
      signal,
    });
  } catch (error) {
    if (isAborted(error, signal)) throw error;
    throw new ChatRequestError(REQUEST_ERROR);
  }

  let payload: unknown;
  try {
    payload = await response.json();
  } catch (error) {
    if (isAborted(error, signal)) throw error;
    throw new ChatRequestError(response.ok ? RESPONSE_ERROR : REQUEST_ERROR);
  }

  if (!response.ok) {
    const details = isRecord(payload) ? payload : {};
    const message = typeof details.error === "string" ? details.error.trim().slice(0, 300) : "";
    throw new ChatRequestError(message || REQUEST_ERROR, details.crisis === true, details.suggest === true);
  }

  if (
    !isRecord(payload) ||
    typeof payload.reply !== "string" ||
    !payload.reply.trim() ||
    typeof payload.crisis !== "boolean" ||
    typeof payload.suggest !== "boolean"
  ) {
    throw new ChatRequestError(RESPONSE_ERROR);
  }

  return { reply: payload.reply.trim(), crisis: payload.crisis, suggest: payload.suggest,
    ...(typeof payload.assistantAt === "number" && Number.isFinite(payload.assistantAt) ? { assistantAt: payload.assistantAt } : {}) };
}
