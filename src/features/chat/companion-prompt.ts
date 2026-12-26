import { QUESTIONS, pickOnboardingAnswers, cleanName, cleanNickname, isStyleId, type Answers, type StyleId } from '../../lib/onboarding.ts';
import type { ConversationContext } from '../memory/conversation-context.ts';

import { openingPreferences } from '../memory/learned-preferences.ts';
import { isCasualOpening, isGreeting } from './conversation-opening.ts';
import { here, chat, voice, search, contextText, commonStart, finalCheck } from './prompt-source.ts';

export { isCasualOpening, isGreeting };
export const COMPANION_CHARACTER = here.성격;
export const SYSTEM_PROMPT = [
  commonStart,
  '말하는 방식\n{{delivery}}\n' + here['말하는 방식'],
  contextText['상황 신호'],
  contextText['개인화 자료'],
  finalCheck + '{{perspective}}{{initiative}}{{check_in}}',
].join('\n\n');

export const WEB_SEARCH_INSTRUCTIONS = '\n## 공개 정보 검색\n' + search['검색 도구'];

// Fixed at session start. Never populate these developer messages from user or retrieval data.
export const voiceTurnPrompts = {
  experience: here['경험을 물을 때'] + '\n' + voice['경험에 답하는 말투'],
  preference: here['취향을 말할 때'],
  unknown: voice['판단 정보가 없을 때'],
  reference: voice['자료 경계'],
  polite: voice.존댓말, casual: voice.반말, omit: voice['호칭 생략'],
  off: voice['농담 생략'], no_teasing: voice['놀림 생략'], short: voice['짧은 맞장구'],
  repeatedShort: voice['연속으로 짧게 답할 때'],
};

// 캐릭터 만나기 질문 3으로 정한 기본 대화 방식. 화면 문구("조용히 들어 줄 거래요" 등)와 실제 답이 맞도록 지시문에 넣는다.
const STYLE_GUIDE: Record<StyleId, string> = {
  listen: contextText['경청 방식'],
  sort: contextText['정리 방식'],
  chat: contextText['수다 방식'],
};

/** 사용자가 처음 만날 때 정한 내 이름·대화 방식. 서버가 계정에서 읽은 값을 다시 거르고, 모르는 값은 버린다. */
export type PromptUser = { nickname?: unknown; style?: unknown };
function userChoices(user: PromptUser | undefined, hereName: string) {
  const nickname = cleanNickname(user?.nickname);
  const style = isStyleId(user?.style) ? user.style : undefined;
  const choices: Record<string, string> = {};
  if (nickname && nickname === hereName) {
    choices.preferred_name_note = contextText['호칭이 같을 때'];
  } else if (nickname) {
    choices.preferred_name = nickname;
    choices.preferred_name_note = contextText['사용자 호칭'];
  }
  if (style) choices.conversation_style = `${STYLE_GUIDE[style]} ${contextText['기본 설정의 우선순위']}`;
  return choices;
}

type Message = { role: 'user' | 'assistant'; content: string };
type PromptOptions = {
  gapMinutes?: number;
  user?: PromptUser;
  hereName?: string;
  recentMessages?: Message[];
  liveHistory?: Message[];
  previousMessages?: Message[];
  mode?: 'chat' | 'voice';
};
export function searchReplyGuidance(requested: boolean, mode: PromptOptions['mode']) {
  if (requested) return '\n' + search['출처 요청'];
  return '\n' + here['검색한 뒤 답할 때'] + (mode === 'voice' ? '' : ' ' + chat['검색 후 부연']);
}

// Bring older exchanges back only when the speaker points back to something.
function refersBack(text: string) {
  // “어제 사려던 우산 무슨 색이었지?” asks for a remembered detail
  // even though the speaker never says “얘기”, “기억” or “말했”.
  const pastDetail = /어제|저번|지난번|아까|예전에|지난주|그날/u.test(text)
    && /(?:무슨|뭐|몇|어떤|어느|어디|누구|언제|얼마|어떻게).{0,35}(?:였|었|했|랬|더)(?:지|나|더라|라|던가|어|을까)(?:요)?[\s?!.~ㅋㅎ]*$/u.test(text.trim());
  if (pastDetail) return true;
  // A speaker can check an earlier statement without a time word. Require a
  // self-reference and an interrogative ending, not a report of someone else's day.
  const quoteCheck = /(?:^|[\s,.!?])(?:내가|제가|나는|저는|난(?=\s))[^.!?。？！\n]{1,100}(?:다고|라고|자고|냐고)\s*했(?:었)?(?:어(?:요)?\s*[?？]|(?:나|던가|지|더라)(?:요)?)[\s?？!~ㅋㅎ]*$/u;
  if (quoteCheck.test(text)) return true;
  return /(?:어제|저번|지난번|아까|예전에|전에|지난주).{0,35}(?:얘기|말한|말했|이야기|기억|추천|골라)|지난\s*대화|그때|그거|그걸|그곳|그\s+(?:일|얘기|이야기|사람|친구)|기억(?:해|나|하지)|얘기했|말했|remember|last time/iu.test(text);
}

function turnGuidance(cue: ConversationContext['turn_cue']) {
  switch (cue) {
    case 'story': return '\n' + here['이야기가 이어질 때'];
    case 'decline': return '\n' + here['화제를 거절할 때'];
    case 'press_agree': return '\n' + here['동의를 재촉할 때'];
    case 'close':
    case 'holding': return '\n' + here['말을 멈출 때'];
    case 'pivot': return '\n' + here['새 화제를 꺼낼 때'];
    default: return '';
  }
}

// Resolve both instruction placements together. A skipped question retires
// the story cue and its suggested detail, including the nearby developer note.
function selectTurn(context: ConversationContext | undefined, latest: string, earlier: boolean) {
  const casual = isCasualOpening(latest);
  const afterChange = !!latest && !!context?.active_turns;
  const recall = earlier && !casual && !afterChange && refersBack(latest);
  // A new Live session may inherit history, never the prior turn's action.
  let cue = latest && !casual ? context?.turn_cue : undefined;
  if ((cue === 'pivot' || cue === 'press_agree') && (recall || context?.new_topic)) cue = undefined;
  const current = !!latest && !casual && !recall && !context?.asks_experience;
  const discussion = current && (!cue || cue === 'engaged' || cue === 'story' || cue === 'perspective');
  const passed = (discussion || (current && cue === 'decline')) && !!context?.skipped_question;
  const motive = (discussion || (current && cue === 'press_agree')) && !afterChange && !!context?.motive_discussed;
  if ((cue === 'story' || cue === 'perspective') && (!current || passed)) cue = undefined;
  const style = current && context?.turn_style;
  // A change of mood cancels the previous invitation to joke or switch topics.
  // Waiting, listening, boundaries and the user's direct requests still take priority.
  const serious = style === 'serious' && cue !== 'holding' && cue !== 'close' && cue !== 'listen';
  const witty = context?.learned_preferences?.humor !== 'off' && (style === 'wit' || style === 'situational_wit') && (cue === 'story' || cue === 'perspective') && !motive;
  // Keep the story cue, but don't prompt for more facts on the reveal itself.
  const spontaneous = witty && style === 'situational_wit';
  if (serious && (cue === 'story' || cue === 'perspective' || cue === 'pivot')) cue = undefined;
  const plain = style === 'plain' && discussion;
  return { casual, afterChange, recall, cue, passed, motive, serious, witty, plain, spontaneous };
}

// No user text, retrieved text or free-form analysis may enter this role.
function turnReminder({ cue, passed, motive, serious, witty, plain, spontaneous }: ReturnType<typeof selectTurn>) {
  if (serious) return here['힘든 기색이 있을 때'];
  if (witty) return spontaneous ? here['먼저 한마디가 떠오를 때'] : here['가볍게 받아칠 때'];
  if (passed) return here['상대가 질문을 넘겼을 때'];
  if (cue === 'listen') return here['듣기만 원할 때'];
  if (plain && !motive) return here['농담을 건넨 다음'];
  if (cue === 'perspective') return here['네 생각을 보탤 때'];
  if (cue === 'story' || (cue === 'engaged' && motive)) return here['새 단서에 반응할 때'];
}

function resolveTurn(context: ConversationContext | undefined, options: PromptOptions) {
  const latest = options.recentMessages?.at(-1);
  const latestText = latest?.role === 'user' ? latest.content : '';
  const greeting = isGreeting(latestText);
  const earlier = !!options.previousMessages?.length;
  const turn = selectTurn(context, latestText, earlier);
  const { casual, afterChange, recall, cue } = turn;
  const skipHistory = casual || afterChange || cue === 'pivot' || cue === 'decline';
  const learned = casual ? openingPreferences(context?.learned_preferences) : context?.learned_preferences;
  const data = {
    learned_preferences: learned,
    retrieved_memories: skipHistory ? [] : context?.retrieved_memories ?? [],
    chat_summary: skipHistory || context?.new_topic || (earlier && !recall) ? '' : context?.chat_summary ?? '',
    app_signals: {
      conversation_mode: options.mode,
      turn_cue: cue,
      // Live starts before a user speaks. Never freeze a turn's permission for the session.
      playful_reply: latestText ? turn.witty : undefined,
      open_detail: !afterChange && cue === 'story' && !turn.spontaneous && !turn.plain ? context?.open_detail : undefined,
      next_subject: cue === 'pivot' ? context?.next_subject : undefined,
      angle: !turn.witty && cue === 'perspective' ? context?.next_subject : undefined,
      new_topic: casual ? undefined : context?.new_topic,
      greeting_only: greeting || undefined,
      minutes_since_previous_message: options.gapMinutes,
    },
    tone_guidance: casual || learned?.humor === 'off' || turn.serious || turn.witty || turn.plain || cue === 'listen'
      ? '' : context?.tone_guidance ?? '',
  };
  return { turn, data, latestText, greeting, skipHistory };
}

// Direct Live receives only the current data via session.thinking.append.
// Session instructions stay on the server and never interpolate transcripts as rules.
export function liveTurnContext(context: ConversationContext, messages: Message[]) {
  const { turn, data } = resolveTurn(context, { recentMessages: messages, mode: 'voice' });
  const skip = turn.casual || turn.cue === 'pivot' || turn.cue === 'decline' || context.new_topic;
  const limit = skip ? 1 : Math.min(8, context.active_turns ?? 8);
  return {
    ...data,
    app_signals: {
      ...data.app_signals,
      serious: turn.serious || undefined,
      skipped_question: turn.passed || undefined,
      motive_discussed: turn.motive || undefined,
      asks_experience: context.asks_experience || undefined,
    },
    recent_messages: messages.slice(-limit).map(m => ({role: m.role, content: m.content.slice(-1000)})),
  };
}

export function companionTurn(answers: Answers = {}, context?: ConversationContext, options: PromptOptions = {}) {
  const { turn, data, latestText, greeting, skipHistory } = resolveTurn(context, options);
  const { casual, recall, cue, motive } = turn;
  const learned = data.learned_preferences;
  const user = learned?.address === 'omit' ? {style: options.user?.style} : options.user;
  const hereName = cleanName(options.hereName ?? '');
  const saved = pickOnboardingAnswers(answers);
  const responses = QUESTIONS.flatMap(q => saved[q.id] ? [{ question: q.text, answer: saved[q.id] }] : []);
  const values: Record<string, string> = {
    here_name: hereName,
    delivery: options.mode === 'voice' ? voice['전달 방식'] : chat['전달 방식'],
    user_persona: JSON.stringify({
      ...userChoices(user, hereName),
      onboarding_answers: responses,
      ...(learned && { learned_preferences: learned }),
    }),
    retrieved_memories: JSON.stringify(data.retrieved_memories),
    chat_summary: JSON.stringify(data.chat_summary),
    // Chat and delegated voice already pass the full exchange as role-tagged input.
    // Live startup has no such input. Its history is not a new request.
    history: options.liveHistory?.length
      ? `${contextText['통화 전 기록']}\n${JSON.stringify(options.liveHistory)}\n`
      : recall && !skipHistory ? `${contextText['이전 대화']}\n${JSON.stringify(options.previousMessages)}\n` : '',
    app_signals: JSON.stringify(data.app_signals),
    tone_guidance: JSON.stringify(data.tone_guidance),
    // Live gets its reminder next to the incoming audio. For text and
    // delegated replies, apply it only to a current user message.
    perspective: !latestText || casual || cue === 'holding' || cue === 'close' || cue === 'decline' || cue === 'listen' ? ''
      : '\n' + (context?.asks_experience ? here['경험을 물을 때'] : here['취향을 말할 때']),
    initiative: (turn.spontaneous || (turn.serious && cue === 'decline') ? '' : turnGuidance(cue))
      + (turn.plain && (turn.passed || motive) ? '\n' + here['농담을 건넨 다음'] : '')
      + (turn.serious && turn.passed ? '\n' + here['상대가 질문을 넘겼을 때'] : '')
      + (motive ? '\n' + here['속뜻이 불분명할 때'] : ''),
    check_in: casual && !greeting ? '\n' + here['가벼운 안부'] : '',
  };
  // Single-pass replacement: values containing template-like text are never expanded again.
  const instructions = SYSTEM_PROMPT.replace(/\{\{(\w+)\}\}/g, (_, key: string) => values[key]);
  const content = turnReminder(turn);
  return { instructions, reminder: content ? { role: 'developer' as const, content } : undefined };
}

// Single-string consumers receive the same rules without a separate input role.
export function companionPrompt(answers: Answers = {}, context?: ConversationContext, options: PromptOptions = {}) {
  const { instructions, reminder } = companionTurn(answers, context, options);
  return reminder ? instructions + '\n' + reminder.content : instructions;
}
