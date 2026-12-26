import type { MemoryMessage } from '../memory/memory.ts';
import type { Answers } from "../../lib/onboarding.ts";
import { companionPrompt, voiceTurnPrompts, type PromptUser } from "../chat/companion-prompt.ts";
import type { ConversationContext } from '../memory/conversation-context.ts';

import { voice as voiceText, search } from '../chat/prompt-source.ts';

export const LIVE_AUDIO_INSTRUCTIONS = '\n' + [
  voiceText.오디오, voiceText['통화 중 맥락'], voiceTurnPrompts.short, voiceTurnPrompts.repeatedShort,
].join('\n');
export const LIVE_SEARCH_INSTRUCTIONS = '\n' + search['통화 중 위임'];

function initialStyle(learned?: ConversationContext['learned_preferences']) {
  return [
    learned?.speech === 'polite' ? voiceTurnPrompts.polite : learned?.speech === 'casual' ? voiceTurnPrompts.casual : '',
    learned?.address === 'omit' && voiceTurnPrompts.omit,
    learned?.humor === 'off' ? voiceTurnPrompts.off : learned?.humor === 'no_teasing' ? voiceTurnPrompts.no_teasing : '',
  ].filter(Boolean).join('\n');
}

export function openingInstructions(opening?: string, learned?: ConversationContext['learned_preferences']) {
  const greeting = opening ? voiceText['온보딩 첫인사'].replace('{{opening}}', () => opening) : voiceText.첫인사;
  return [greeting, initialStyle(learned)].filter(Boolean).join('\n');
}

/** Server-owned configuration: the caller supplies SDP and persona, never model/tools/instructions. */
export function liveSessionRequest(value: unknown, model = "gpt-live-1", voice = "noeul", onboardingAnswers: Answers = {}, context?: ConversationContext, hereName?: string, recentMessages: MemoryMessage[] = [], user?: PromptUser) {
  const body = value as Record<string, unknown> | null;
  if (!body || typeof body.sdp !== "string" || !body.sdp.startsWith("v=0") || body.sdp.length > 60_000
    || (body.dcid !== undefined && body.dcid !== 4)
    || (body.standby !== undefined && body.standby !== false)) {
    throw new Error("invalid_sdp");
  }
  const style = initialStyle(context?.learned_preferences);
  const common = companionPrompt(onboardingAnswers, context, { user, hereName, mode: 'voice', liveHistory: recentMessages })
    + LIVE_AUDIO_INSTRUCTIONS + (style ? '\n' + voiceText['통화 시작 시 말투'] + '\n' + style : '');
  return {
    session: {
      model, instructions: common + LIVE_SEARCH_INSTRUCTIONS, audio: { output: { voice } }, store: false,
      delegation: { type: "client" },
      input: [{ type: "message", role: "developer", content: [{ type: "input_text", text: openingInstructions(undefined, context?.learned_preferences) }] }],
    },
    transport: { type: "webrtc", sdp: body.sdp, ...(body.dcid === 4 ? { dcid: 4 } : {}) },
  };
}
