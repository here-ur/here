import type { MemoryMessage } from '../memory/memory.ts';
import type { Answers } from "../../lib/onboarding.ts";
import { companionPrompt, type PromptUser } from "../chat/companion-prompt.ts";
import type { ConversationContext } from '../memory/conversation-context.ts';

export const LIVE_SEARCH_INSTRUCTIONS = "\n공개 웹 검색을 요청받거나 최신 공개 정보가 필요하면 client delegation으로 넘겨. 위임 결과가 오면 그 결과를 바탕으로 답해. 웹 검색을 하지 않았거나 위임 결과를 받지 못했으면 최신 정보라고 단정하지 마. 출처는 이름만 말하고 URL은 읽지 마. 위기 대응을 지연시키지 마.";

/** Server-owned configuration: the caller supplies SDP and persona, never model/tools/instructions. */
export function liveSessionRequest(value: unknown, model = "gpt-live-1", voice = "noeul", onboardingAnswers: Answers = {}, context?: ConversationContext, hereName?: string, recentMessages: MemoryMessage[] = [], user?: PromptUser) {
  const body = value as Record<string, unknown> | null;
  if (!body || typeof body.sdp !== "string" || !body.sdp.startsWith("v=0") || body.sdp.length > 60_000
    || (body.dcid !== undefined && body.dcid !== 4)
    || (body.standby !== undefined && body.standby !== false)) {
    throw new Error("invalid_sdp");
  }
  return {
    session: {
      model, instructions: companionPrompt(onboardingAnswers, context, { hereName, user, mode: 'voice', recentMessages }) + LIVE_SEARCH_INSTRUCTIONS, audio: { output: { voice } }, store: false,
      delegation: { type: "client" },
      input: [{ type: "message", role: "developer", content: [{ type: "input_text", text: "사용자가 먼저 말하기를 기다리지 말고, 지금 바로 한국어로 짧게 인사하세요. 인사한 뒤에는 사용자의 말을 기다리세요." }] }],
    },
    transport: { type: "webrtc", sdp: body.sdp, ...(body.dcid === 4 ? { dcid: 4 } : {}) },
  };
}
