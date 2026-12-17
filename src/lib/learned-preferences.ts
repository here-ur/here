// Only user-authored conversation turns enter this parser. Keep the persisted
// vocabulary finite. Unrecognised wording leaves existing preferences alone.
export type LearnedPreferences = {
  support?: 'listen_first' | 'advice_welcome';
  suggestions?: 'welcome' | 'on_request';
  speech?: 'polite' | 'casual';
  address?: 'omit';
  humor?: 'off' | 'no_teasing';
};

export const preferenceKeys = ['support', 'suggestions', 'speech', 'address', 'humor'] as const;

// A greeting should respect boundaries without reintroducing a prior subject.
export function openingPreferences(value?: LearnedPreferences): LearnedPreferences | undefined {
  if (!value) return;
  const {speech, address, humor} = value;
  if (speech || address || humor) return {...(speech && {speech}), ...(address && {address}), ...(humor && {humor})};
}

export type PreferenceChange = {
  [K in keyof Required<LearnedPreferences>]: { key: K; value: NonNullable<LearnedPreferences[K]> | null }
}[keyof LearnedPreferences];

export function isLearnedPreferences(value: unknown): value is LearnedPreferences {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return false;
  const prototype = Object.getPrototypeOf(value);
  if (prototype !== Object.prototype && prototype !== null) return false;
  const record = value as Record<string, unknown>;
  return Object.keys(record).every(key =>
    (key === 'speech' && (record[key] === 'polite' || record[key] === 'casual')) ||
    (key === 'address' && record[key] === 'omit') ||
    (key === 'humor' && (record[key] === 'off' || record[key] === 'no_teasing')) ||
    (key === 'support' && (record[key] === 'listen_first' || record[key] === 'advice_welcome')) ||
    (key === 'suggestions' && (record[key] === 'welcome' || record[key] === 'on_request')));
}

const ongoing = /^(?:앞으로(?:는|도|부턴|부터는)?|앞으론|다음부터(?:는|도)?|다음부턴|이제부터(?:는)?|이제부턴|이제는|이젠|항상|언제나)/;
const usual = /^(?:평소(?:에는|에는요|엔|에도|에|는)?|보통(?:은|때는)?|원래(?:는)?|대체로)/;
const self = /^(?:나는|난|저는|전)/;
const concern = /^(?:(?:내가|제가)?(?:고민(?:이|거리가)?있을때|(?:고민|힘든일|속상한일)(?:을|를)?(?:너한테|네게)?(?:얘기|이야기|말)(?:할때|하면)|(?:힘들|속상할)때))(?:에는|엔|는|마다)?/;
const temporary = /오늘|이번|지금|당장|잠깐|딱한번|어제|그때만/;
const opinion = /(?:주(?:는|시는)|받는|듣는|받을수있는)?(?:쪽이|편이|것이|것을|게|걸|거를|것은|거가|거)?(?:좀|더|훨씬)?(?:좋아(?:해)?|편해|편안해|선호해)(?:요)?$/;
const directive = /(?:줘|주세요|주면좋겠어|주셨으면좋겠어|줬으면좋겠어)(?:요)?$/;
// Match the whole action. Unrestricted substrings also match third-party
// stories and reversals such as "추천해 주는 게 좋다는 뜻은 아니야".
const comparedAdvice = /^(?:조언|해결책|해법|방법|답)(?:은|을|를)?(?:부터|먼저)?(?:말해주는|말하기|제시하는|하는|하지|주는|듣는)?(?:것|거)?(?:보다는|보다|보단|대신|말고)/;
const comparedListening = /^(?:그냥)?(?:들어주는|듣는)(?:것|거)?(?:보다는|보다|대신|말고)/;
const listen = /^(?:우선|먼저|그냥|일단|끝까지|가만히|차분히|조용히|(?:내|제)?(?:얘기|얘길|이야기|말|고민)(?:부터|를|을|만|에)?)*(?:들어|귀기울여)$/;
const advice = /^(?:우선|먼저|바로|솔직하게|차라리|구체적인|현실적인|내게|제게|나한테|저한테)*(?:조언|해결책|방법|해법)(?:을|를|이|부터)?(?:한가지|하나)?(?:를|라도)?(?:먼저|바로)?(?:말해|알려|제안해|제시해|해|받|듣)?$/;
const suggestion = /^(?:네가|니가|너가|먼저|가끔|종종|굳이|새로운|좋은|나한테|나에게|아이디어를|뭔가를?)*(?:추천|제안)(?:을|이|해도|해줘도|해주면)?(?:먼저)?(?:해|받|듣)?$/;
const adviceOnRequest = /^(?:조언(?:은|을)?)?(?:내가|제가)(?:먼저)?(?:물어볼때|부탁할때|원할때)만(?:조언)?(?:을)?(?:해)?$/;
const onlyIfAsked = /^(?:(?:추천|제안)(?:은|을)?)?(?:내가|제가)?(?:먼저)?(?:(?:부탁|요청|질문)(?:할때|하면)|물어(?:볼때|보면)|원할때)(?:에)?만(?:먼저)?(?:추천|제안)?(?:을|를)?(?:해)?$/;
const declineSuggestion = /^(?:(?:네가|니가|너가|먼저|자꾸|불쑥|계속))*(?:추천|제안)(?:을)?(?:먼저)?(?:해주는|하는|받는)(?:것은|건|게|건좀|게좀|건조금)?(?:부담스러워|부담돼|싫어|불편해|별로야)(?:요)?$/;
const avoidSuggestion = /^(?:먼저)?(?:추천|제안)(?:은|는|을)?(?:먼저)?(?:하지|해주지)(?:말아줘|말아주세요|말아줘요|마|마세요)$/;

function clearPreference(text: string): PreferenceChange[] {
  const end = /(?:은|는|을|를|도)?(?:이제|전부|모두|다)?(?:잊어줘|잊어주세요|잊어|삭제해줘|삭제해주세요|지워줘|지워주세요|기억하지마|기억하지말아줘|기억하지마세요)(?:요)?$/;
  if (!end.test(text)) return [];
  const topic = text.replace(end, '').replace(/^(?:(?:예전에|아까|전에|내가|제가|말한|그|내|나의|제))*/, '');
  if (/^(?:대화(?:방식|스타일)?(?:에대한|관련)?선호(?:도)?|대화방식|대화스타일)$/.test(topic)) {
    return preferenceKeys.map(key => ({key, value:null}));
  }
  if (/^(?:말투|존댓말|반말)(?:선호|설정|기억)?$/.test(topic)) return [{key:'speech',value:null}];
  if (/^호칭(?:선호|설정|기억)?$/.test(topic)) return [{key:'address',value:null}];
  if (/^(?:농담|장난|유머)(?:선호|설정|기억)?$/.test(topic)) return [{key:'humor',value:null}];
  // "내가 조언을 좋아한다고 했던 건 잊어줘" revokes the named
  // preference, without inferring an opposite. No third-party subjects.
  const recalled = topic.match(/^(조언|경청|추천|제안)(?:을|를)?(?:먼저)?(?:받는걸|듣는걸)?(?:좋아|선호|원)한다고(?:했던|한|말했던|말한)(?:것|거|건|말|기억)$/);
  if (recalled) {
    const key = /^(?:추천|제안)$/.test(recalled[1]) ? 'suggestions' : 'support';
    return [{key, value:null}];
  }
  if (/^(?:조언|경청|고민상담)(?:에대한|관련)?(?:선호(?:도)?|취향|기억)$/.test(topic)) return [{key:'support', value:null}];
  if (/^(?:추천|제안)(?:에대한|관련)?(?:선호(?:도)?|취향|기억)$/.test(topic)) return [{key:'suggestions', value:null}];
  return [];
}

// A direct boundary is sufficient. No inference from the user's own register,
// number of messages, a laugh, or a description of somebody else's behaviour.
// Store only a refusal of address, never names or text extracted from dialogue.
function styleRequest(text: string): PreferenceChange | undefined {
  const action = text.replace(/^(?:나한테(?:는)?|저한테(?:는)?|나를|저를|나|저|우리|그냥|좀|다시|이제)+/, '');
  if (/^(?:존댓말|존대)(?:이|가|로하는게)?(?:더)?편해(?:요)?$/.test(action)) return {key:'speech',value:'polite'};
  if (/^(?:말놓자|반말하자|반말(?:이|로하는게)?(?:더)?편해(?:요)?)$/.test(action)) return {key:'speech',value:'casual'};
  if (/^(?:존댓말|존대)(?:로|을)?(?:좀)?(?:해|말해|얘기해|써)(?:줘|주세요|줘요|주라|주면좋겠어)?$/.test(action)
    || /^(?:반말(?:은|을)?(?:하지|쓰지)|말(?:을)?놓지)(?:마|마세요|말아줘|말아주세요)$/.test(action)) {
    return {key:'speech', value:'polite'};
  }
  if (/^(?:반말(?:로|을)?(?:해|써|말해|얘기해)|말(?:을)?(?:편하게)?놔|편하게말해)(?:줘|주세요|줘요|도돼|도돼요|주라|주면좋겠어)?$/.test(action)
    || /^(?:말(?:을)?놓아도|말(?:을)?편하게해도)돼(?:요)?$/.test(action)
    || /^(?:존댓말(?:은|을)?(?:하지|쓰지)|존대하지)(?:마|마세요|말아줘|말아주세요)$/.test(action)) {
    return {key:'speech', value:'casual'};
  }
  if (/^(?:(?:내|제)?(?:이름|별명|닉네임)(?:을|은|으로)?|(?:그|그런)(?:이름|별명|호칭)(?:은|으로)?|그렇게|(?!.*(?:친구|동생|그애|걔|엄마|아빠|[을를]))[가-힣]{1,6}라고)(?:좀)?(?:부르지|불러주지|쓰지)(?:마|마세요|말아줘|말아주세요)$/.test(action)
    || /^(?:그|그런)(?:호칭|별명)(?:은|이)?(?:싫어|불편해|별로야)(?:요)?$/.test(action)) {
    return {key:'address', value:'omit'};
  }
  if (/^(?:내|제)?이름(?:을|으로)?불러도돼(?:요)?$/.test(action)) return {key:'address', value:null};
  if (/^놀리지(?:마|마세요|말아줘|말아주세요)$/.test(action)) return {key:'humor', value:'no_teasing'};
  if (/^(?:그런|그|이런|이|괜히|먼저|자꾸|같은)?(?:농담|장난|드립)(?:은|을|도)?(?:좀)?(?:(?:하지|치지|걸지|던지지)(?:마|마세요|말아줘|말아주세요)|싫어|불편해|별로야)(?:요)?$/.test(action)) return {key:'humor', value:'off'};
  if (/^(?:농담|장난)(?:은|을|도)?(?:다시)?(?:해도|쳐도)돼(?:요)?$/.test(action)) return {key:'humor', value:null};
}

function preferenceInSentence(raw: string, temporaryTurn: boolean): PreferenceChange[] {
  if (/[?？]/.test(raw)) return [];
  let text = raw.replace(/[\s,.!，。！~…]+/gu, '');
  const clear = clearPreference(text);
  if (clear.length) return clear;
  if (temporary.test(text)) return [];

  // A first-person evaluation is evidence by itself. A bare imperative needs
  // an explicit standing scope, such as "앞으로" or "고민을 말할 때".
  let standing = false;
  let personal = false;
  let future = false;
  let duringConcern = false;
  text = text.replace(/^(?:사실은?|솔직히|근데|아니요|아니|생각이바뀌었어)/, '');
  let matched: RegExpMatchArray | null;
  while ((matched = text.match(ongoing) ?? text.match(usual) ?? text.match(concern) ?? text.match(self))) {
    if (ongoing.test(matched[0])) future = true;
    if (self.test(matched[0])) personal = true;
    if (concern.test(matched[0])) duringConcern = true;
    if (!self.test(matched[0])) standing = true;
    text = text.slice(matched[0].length);
  }
  if (temporaryTurn && !standing) return [];
  const style = styleRequest(text);
  if (style && !duringConcern) return [style];
  if (declineSuggestion.test(text) || (standing && avoidSuggestion.test(text))) {
    return [{key:'suggestions', value:'on_request'}];
  }
  const ending = text.match(opinion) ?? (standing ? text.match(directive) : null);
  if (!ending) return [];
  const action = text.slice(0, -ending[0].length);
  const explicitScope = standing || personal || /보다는?|대신|말고|선호해|나한테|내게|저한테|제게/.test(text);
  if (!explicitScope) return [];
  // Liking the act of giving advice need not imply wanting to receive it.
  if (/(?:해주는|들어주는)(?:걸|것을)좋아해/.test(text) && !/네가|니가|너가|나한테|내얘기|내게/.test(text)) return [];
  if (action.includes('조언') && adviceOnRequest.test(action)) return [{key:'support', value:'listen_first'}];
  if (/(?:추천|제안)/.test(action) && onlyIfAsked.test(action)) return [{key:'suggestions', value:'on_request'}];
  const listeningAction = action.replace(comparedAdvice, '');
  if (listen.test(listeningAction) || (listeningAction !== action && /^공감(?:이|해)?$/.test(listeningAction))) return [{key:'support', value:'listen_first'}];
  if (advice.test(action.replace(comparedListening, ''))) return [{key:'support', value:'advice_welcome'}];
  if (suggestion.test(action) && (future || action.includes('먼저'))) {
    return duringConcern ? [{key:'support',value:'advice_welcome'}] : [{key:'suggestions',value:'welcome'}];
  }
  return [];
}

function userSentences(text: string): string[] {
  if (!text || text.length > 8000 || /["'“”‘’「」『』`]/u.test(text)) return [];
  if (/(?:라고|라는\s*말(?:을)?)\s*(?:친구|상대|엄마|아빠|동생|그\s*사람)|(?:친구|상대|엄마|아빠|동생)가\s*(?:말한|한)\s*(?:말|대사)|(?:이렇게|이런(?:\s*식으로)?)\s*말(?:했|하더|했대)|대사\s*연습|예시(?:야|예요|입니다)/.test(text)) return [];
  return text.match(/[^.!?。！？\n]+[.!?。！？]*/gu) ?? [];
}

/** Last explicit statement about each dimension wins within one user turn. */
export function extractPreferenceChanges(userText: string): PreferenceChange[] {
  // Allow a quoted form of address only when the entire utterance rejects it.
  // Quoted dialogue and third-party reports remain ineligible.
  if (/^\s*(?:앞으로(?:는)?\s*)?(?:나를?|저를?)?\s*[“‘"'][가-힣a-zA-Z]{1,12}[”’"'](?:이)?라고\s*부르지\s*(?:마|마세요|말아\s*줘|말아\s*주세요)[. !]*$/u.test(userText)) {
    return [{key:'address',value:'omit'}];
  }
  const temporaryTurn = temporary.test(userText);
  const changes = new Map<keyof LearnedPreferences, PreferenceChange>();
  for (const raw of userSentences(userText)) {
    // Split coordinated requests only when each clause is a complete directive.
    const parts = raw.split(/(?<=줘|마|주세요|마세요|돼)[,，]\s*/u);
    const parsed = parts.map(part => preferenceInSentence(part.trim(), temporaryTurn));
    if (parsed.length > 1 && parsed.some(part => !part.length)) continue;
    for (const change of parsed.flat()) changes.set(change.key, change);
  }
  return [...changes.values()];
}

type PreferenceFeedback = {
  [K in keyof Required<LearnedPreferences>]: { key: K; value: NonNullable<LearnedPreferences[K]> }
}[keyof LearnedPreferences];

const positiveFeedback = /^(?:정말|좀|꽤|한결|훨씬|진짜|되게|마음이|나는|전|저는|나한텐|저한텐)*(?:편했어|편했네|편하더라|편안했어|도움(?:이)?(?:됐어|되더라|됐네)|좋았어|좋더라|안심됐어)(?:요)?$/;
const unwelcomeFeedback = /^(?:조금|좀|꽤|오히려|너무|되게|솔직히|나는|저는|나한텐|저한텐)*(?:부담(?:이)?됐어|부담스러웠어|부담스럽더라|부담되더라|불편했어|불편하더라)(?:요)?$/;
const concreteAdvice = /^(?:먼저|구체적으로|직접|하나씩|차근차근)*(?:방법|해결책|조언)(?:을|를)?(?:하나|한가지|먼저)?(?:정리해|알려|제안해|제시해|말해|해)$/;

function feedbackInSentence(raw: string): PreferenceFeedback | undefined {
  if (/[?？]/.test(raw)) return;
  const text = raw.replace(/[\s,.!，。！~…]+/gu, '').replace(/^(?:근데|아까|방금|그렇게|오늘은?|이번에|네가|니가|너가)*/, '');
  // Require both the specific response behaviour and the user's reaction in
  // the same sentence. A bare acknowledgement can apply to almost anything.
  const pair = text.match(/^(.+?)(?:주니까|주니|줘서|주셔서|주시니까|하니까|해서)(.+)$/);
  if (!pair) return;
  const [, action, reaction] = pair;
  if (action.includes('먼저') && suggestion.test(action)) {
    if (positiveFeedback.test(reaction)) return {key:'suggestions', value:'welcome'};
    if (unwelcomeFeedback.test(reaction)) return {key:'suggestions', value:'on_request'};
  }
  const calmerAfterListening = /^(?:내|제)?마음(?:을)?(?:추스르|가라앉히|진정시키)기(?:가)?(?:조금|한결|훨씬|더)*(?:수월했어|쉬웠어)(?:요)?$/;
  if (listen.test(action) && (positiveFeedback.test(reaction) || calmerAfterListening.test(reaction))) {
    return {key:'support', value:'listen_first'};
  }
  if (!positiveFeedback.test(reaction)) return;
  if (concreteAdvice.test(action)) return {key:'support', value:'advice_welcome'};
}

/** Observations only. The store decides whether evidence from separate
 * conversations is strong enough. An explicit setting or deletion overrides
 * observations from the same turn; mixed feedback is not a vote. */
export function extractPreferenceFeedback(userText: string): PreferenceFeedback[] {
  const sentences = userSentences(userText);
  if (!sentences.length || /오늘만|이번만|이번에만|예외|가정하면/.test(userText.replace(/\s+/gu,''))) return [];
  const excluded = new Set(extractPreferenceChanges(userText).map(change => change.key));
  const observed = new Map<keyof LearnedPreferences, PreferenceFeedback>();
  for (const sentence of sentences) {
    const feedback = feedbackInSentence(sentence);
    if (!feedback || excluded.has(feedback.key)) continue;
    const previous = observed.get(feedback.key);
    if (previous && previous.value !== feedback.value) {
      observed.delete(feedback.key);
      excluded.add(feedback.key);
    } else {
      observed.set(feedback.key, feedback);
    }
  }
  return [...observed.values()];
}

export function applyPreferenceChanges(existing: LearnedPreferences, changes: PreferenceChange[]): LearnedPreferences {
  const result = {...existing};
  for (const change of changes) {
    if (change.value === null) delete result[change.key];
    else Object.assign(result, {[change.key]: change.value});
  }
  return result;
}
