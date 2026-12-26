// Server and local export only. Keep data from a member/session out of this module.
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { DEFAULT_COMPANION } from '../../lib/onboarding.ts';

export function sections<const K extends string>(source: string, headings: readonly K[], fields: Partial<Record<K, string[]>> = {}) {
  const blocks = source.replace(/\r\n?/g, '\n').trim().split(/^## +/m);
  const result = {} as Record<K, string>;
  if (blocks.shift()) throw new Error('첫 문단 앞에 ## 제목이 필요해요.');
  for (const block of blocks) {
    const [title, ...lines] = block.split('\n');
    const key = title.trim() as K;
    if (!headings.includes(key) || Object.hasOwn(result, key)) throw new Error('알 수 없거나 중복된 프롬프트 제목 ' + key);
    const body = lines.join('\n').trim();
    const names = Array.from(body.matchAll(/\{\{(\w+)\}\}/g), match => match[1]);
    if (names.sort().join() !== [...(fields[key] ?? [])].sort().join() || /\{\{|\}\}/.test(body.replace(/\{\{\w+\}\}/g, ''))) {
      throw new Error('프롬프트 변수 확인 필요 ' + key);
    }
    result[key] = body;
  }
  for (const key of headings) if (!result[key]) throw new Error('프롬프트 내용 누락 ' + key);
  return result;
}

// Literal paths let Next trace each Markdown input into the server bundle.
const root = process.cwd();
const situations = [
  '동의를 재촉할 때', '이야기가 이어질 때', '네 생각을 보탤 때', '듣기만 원할 때',
  '새 단서에 반응할 때', '상대가 질문을 넘겼을 때', '속뜻이 불분명할 때',
  '먼저 한마디가 떠오를 때', '가볍게 받아칠 때', '농담을 건넨 다음', '힘든 기색이 있을 때', '화제를 거절할 때', '말을 멈출 때', '새 화제를 꺼낼 때',
  '가벼운 안부', '경험을 물을 때', '취향을 말할 때', '검색한 뒤 답할 때',
] as const;
export const here = sections(readFileSync(join(root, 'prompts/here.md'), 'utf8'), [
  '정체성', '성격', '대화 원칙', '말하는 방식', '실제로 보낼 한마디',
  ...situations,
], {정체성: ['here_name']});
export const chat = sections(readFileSync(join(root, 'prompts/channels/chat.md'), 'utf8'), ['전달 방식', '검색 후 부연']);
export const voice = sections(readFileSync(join(root, 'prompts/channels/voice.md'), 'utf8'), [
  '전달 방식', '오디오', '통화 중 맥락', '첫인사', '존댓말', '반말', '호칭 생략', '농담 생략', '놀림 생략', '통화 시작 시 말투', '짧은 맞장구', '연속으로 짧게 답할 때', '경험에 답하는 말투', '한국어 음성 인식', '온보딩 첫인사', '판단 정보가 없을 때', '자료 경계',
], {'온보딩 첫인사': ['opening']});
export const search = sections(readFileSync(join(root, 'prompts/channels/search.md'), 'utf8'), [
  '검색 도구', '출처 요청', '통화 중 위임', '통화 중 조회', '외부 서비스',
]);
export const contextText = sections(readFileSync(join(root, 'prompts/channels/context.md'), 'utf8'), [
  '상황 신호', '개인화 자료', '통화 전 기록', '이전 대화',
  '경청 방식', '정리 방식', '수다 방식', '호칭이 같을 때', '사용자 호칭', '기본 설정의 우선순위',
], {'개인화 자료': ['user_persona', 'retrieved_memories', 'chat_summary', 'history', 'app_signals', 'tone_guidance']});

export const commonStart = [here.정체성, here.성격].join('\n') + '\n\n' + here['대화 원칙'];
export const finalCheck = '실제로 보낼 한마디\n' + here['실제로 보낼 한마디'];

// No account, dynamic history, credentials, tool names or pending user data.
export function portablePrompt() {
  return [
    commonStart.replace('{{here_name}}', DEFAULT_COMPANION),
    '말하는 방식\n' + here['말하는 방식'],
    '글로 대화할 때\n' + chat['전달 방식'],
    '음성으로 대화할 때\n' + voice['전달 방식'] + '\n' + voice.오디오,
    search['외부 서비스'],
    '아래에서는 지금 상황에 해당하는 항목만 적용해.',
    ...situations.map(title => title + '\n' + here[title]
      + (title === '검색한 뒤 답할 때' ? '\n글로 답할 때는 ' + chat['검색 후 부연'] : '')),
    finalCheck,
  ].join('\n\n') + '\n';
}
