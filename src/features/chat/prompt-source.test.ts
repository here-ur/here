import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import humor from '../../../prompts/tests/humor.json' with { type: 'json' };
import dialogue from '../../../prompts/tests/dialogue.json' with { type: 'json' };
import exchanges from '../../../prompts/tests/exchange.json' with { type: 'json' };
import scenarios from '../../../prompts/tests/scenarios.json' with { type: 'json' };
import { chatRequestContext } from './chat-request-context.ts';
import { companionPrompt, searchReplyGuidance, voiceTurnPrompts } from './companion-prompt.ts';
import { emptyContext } from '../memory/conversation-context.ts';
import { liveSessionRequest, openingInstructions } from '../voice/live-session.ts';
import { DEFAULT_COMPANION } from '../../lib/onboarding.ts';
import { chat, here, portablePrompt, search, sections, voice } from './prompt-source.ts';
import { wantsSources } from './web-search-protocol.ts';

test('불완전한 원본은 배포하거나 내보내지 않는다', () => {
  const read = (s: string) => sections(s, ['이름', '본문'], { 이름: ['name'] });
  assert.equal(read('## 이름\r\n{{name}}\r\n## 본문\r\n내용').본문, '내용');
  for (const s of [
    '## 이름\n{{name}}', '## 이름\n{{name}}\n## 본문\n ',
    '## 이름\n{{name}}\n## 본문\nA\n## 본문\nB', '## 이름\n{{name}}\n## 오타\nB',
    '## 이름\n없음\n## 본문\nB', '## 이름\n{{name}}{{name}}\n## 본문\nB',
    '## 이름\n{{name}}\n## 본문\n{{unknown}}', '## 이름\n{{name}}\n## 본문\n{{오타}}',
  ]) assert.throws(() => read(s));
});

test('외부용 TXT는 전체 대화 원칙을 담고 앱 신호, 도구 이름, 계정 데이터는 제외한다', () => {
  const file = readFileSync(new URL('../../../prompts/exports/here.txt', import.meta.url), 'utf8');
  const marker = 'QA_TEST_ONLY_7249';
  const request = companionPrompt({}, { ...emptyContext(), chat_summary: marker }, { hereName: '테스트별명' });
  assert.ok(request.includes(marker));
  assert.equal(file, portablePrompt(), 'npm run prompts:export로 공유본을 갱신하세요.');
  assert.ok(!file.includes(marker) && !file.includes('테스트별명'));
  for (const body of [...Object.values(here), ...Object.values(chat), voice['전달 방식'], voice.오디오, search['외부 서비스']]) {
    assert.ok(file.includes(body.replace('{{here_name}}', DEFAULT_COMPANION)));
  }
  assert.doesNotMatch(file, /\{\{|\}\}|turn_cue|playful_reply|next_subject|open_detail|new_topic|learned_preferences|minutes_since_previous_message|search_web|client delegation|https?:\/\//);
});

test('글, 위임, Live 및 모바일 통화에 공통 원칙이 한 번씩 포함되고 전용 지시는 구분된다', () => {
  const live = liveSessionRequest({ sdp: 'v=0' });
  const text = companionPrompt({}, undefined, { mode: 'chat' });
  const delegated = companionPrompt({}, undefined, { mode: 'voice' });
  for (const prompt of [text, delegated, live.session.instructions]) {
    for (const block of [here.정체성.replace('{{here_name}}', DEFAULT_COMPANION), here.성격, here['대화 원칙'], here['말하는 방식'], here['실제로 보낼 한마디']]) {
      assert.equal(prompt.split(block).length, 2);
    }
    assert.equal(prompt.includes(chat['전달 방식']), prompt === text);
    assert.equal(prompt.includes(voice['전달 방식']), prompt !== text);
    assert.equal(prompt.includes(voice.오디오), prompt === live.session.instructions);
    assert.doesNotMatch(prompt, /\{\{\w+\}\}/);
  }
  assert.ok(live.session.instructions.endsWith(search['통화 중 위임']));
  assert.deepEqual(voiceTurnPrompts, {
    experience: here['경험을 물을 때'] + '\n' + voice['경험에 답하는 말투'], preference: here['취향을 말할 때'],
    unknown: voice['판단 정보가 없을 때'], reference: voice['자료 경계'],
    polite: voice.존댓말, casual: voice.반말, omit: voice['호칭 생략'],
    off: voice['농담 생략'], no_teasing: voice['놀림 생략'], short: voice['짧은 맞장구'],
    repeatedShort: voice['연속으로 짧게 답할 때'],
  });
  for (const body of Object.values(voiceTurnPrompts)) assert.ok(body.length <= 2000);
});

test('이름, 기억, 첫마디의 문자열이 새 변수로 확장되지 않는다', () => {
  const raw = '표식 $& {{app_signals}} {{delivery}}';
  const prompt = companionPrompt({}, { ...emptyContext(), chat_summary: raw }, { hereName: '보리' });
  assert.ok(prompt.includes(JSON.stringify(raw)));
  assert.ok(prompt.includes(here.정체성.replace('{{here_name}}', '보리')));
  assert.ok(openingInstructions(raw).includes(raw));
});

test('대화 상황에 해당하는 추가 원칙만 글과 위임 답변에 넣는다', () => {
  for (const mode of ['chat', 'voice'] as const) {
    for (const [turn_cue, block] of [
      ['press_agree', '동의를 재촉할 때'], ['holding', '말을 멈출 때'],
      ['perspective', '네 생각을 보탤 때'], ['listen', '듣기만 원할 때'],
      ['story', '이야기가 이어질 때'], ['decline', '화제를 거절할 때'],
      ['close', '말을 멈출 때'], ['pivot', '새 화제를 꺼낼 때'],
    ] as const) {
      const text = companionPrompt({}, { ...emptyContext(), turn_cue }, { mode, recentMessages: [{role: 'user', content: '그래'}] });
      assert.ok(text.includes(here[block]));
    }
    const checkIn = companionPrompt({}, emptyContext(), { mode, recentMessages: [{role: 'user', content: '뭐해?'}] });
    assert.ok(checkIn.includes(here['가벼운 안부']));
    assert.ok(!checkIn.includes(here['취향을 말할 때']));
    assert.ok(searchReplyGuidance(false, mode).includes(here['검색한 뒤 답할 때']));
    assert.equal(searchReplyGuidance(false, mode).includes(chat['검색 후 부연']), mode === 'chat');
    assert.equal(searchReplyGuidance(true, mode).trim(), search['출처 요청']);
  }
});

test('거절한 화제의 요약과 이전 기록이 회상 신호로 되살아나지 않는다', () => {
  for (const mode of ['chat', 'voice'] as const) {
    const context = { ...emptyContext(), turn_cue: 'decline' as const, next_subject: '오래된 추천',
      chat_summary: '오래된 요약', retrieved_memories: [{summary: '오래된 기억', at: '2026-12-01T00:00:00Z'}] };
    const prompt = companionPrompt({}, context, { mode, recentMessages: [{role: 'assistant', content: '얘기할까?'},
      {role: 'user', content: '그 얘기 재미없어'}], previousMessages: [{role: 'user', content: '오래된 기록'}] });
    assert.ok(prompt.includes(here['화제를 거절할 때']));
    assert.ok(!prompt.includes(here['말을 멈출 때']));
    assert.doesNotMatch(prompt, /오래된|next_subject":/);
  }
});

test('질문이 이어져도 새 단서를 받을 수 있고, 회상과 경험 질문은 직접 처리한다', () => {
  for (const mode of ['chat', 'voice'] as const) {
    const recentMessages = [
      { role: 'assistant' as const, content: '무슨 곡이야?' }, { role: 'user' as const, content: '친구 노래야' },
      { role: 'assistant' as const, content: '부탁받았어?' }, { role: 'user' as const, content: '몰래 불러 줬어' },
    ];
    const story = { ...emptyContext(), turn_cue: 'story' as const, open_detail: '친구가 노래를 들은 뒤의 반응' };
    const active = companionPrompt({}, story, { mode, recentMessages });
    assert.ok(active.includes(here['이야기가 이어질 때']));
    assert.ok(active.includes(story.open_detail));
    assert.doesNotMatch(active, /recent_question_turns/);
    const passed = companionPrompt({}, { ...story, skipped_question: true, motive_discussed: true }, { mode, recentMessages });
    assert.ok(passed.includes(here['상대가 질문을 넘겼을 때']));
    assert.ok(passed.includes(here['속뜻이 불분명할 때']));
    assert.ok(!passed.includes(here['이야기가 이어질 때']));
    for (const flags of [story, { ...story, motive_discussed: true as const, skipped_question: true as const }]) {
      const memory = companionPrompt({}, flags, {mode, previousMessages: recentMessages,
        recentMessages: [{role: 'user', content: '어제 내가 무슨 노래 불렀는지 기억해?'}]});
      assert.match(memory, /친구 노래야/);
      const experience = companionPrompt({}, { ...flags, asks_experience: true }, {mode,
        recentMessages: [{role: 'user', content: '넌 그런 적 있어?'}]});
      assert.ok(experience.includes(here['경험을 물을 때']));
      for (const prompt of [memory, experience]) {
        assert.doesNotMatch(prompt, /"turn_cue":|친구가 노래를 들은 뒤의 반응/);
        assert.ok(!prompt.includes(here['이야기가 이어질 때']));
        assert.ok(!prompt.includes(here['속뜻이 불분명할 때']));
        assert.ok(!prompt.includes(here['상대가 질문을 넘겼을 때']));
      }
    }
  }
});

test('평소 수다와 분석 누락 시 장난을 꺼 두고 Live 시작 시에는 직전 허용 여부를 고정하지 않는다', () => {
  const recentMessages = [{role:'user' as const, content:'나 오늘 일찍 나왔어 ㅋㅋ'}];
  const neutral = {...emptyContext(), turn_cue:'perspective' as const};
  for (const mode of ['chat', 'voice'] as const) {
    for (const context of [undefined, neutral, {...neutral, turn_style:'plain' as const}]) {
      const text = companionPrompt({}, context, {mode, recentMessages});
      assert.match(text, /"playful_reply":false/);
      assert.ok(!text.includes(here['가볍게 받아칠 때']));
      assert.ok(!text.includes(here['먼저 한마디가 떠오를 때']));
    }
    for (const turn_cue of ['story', 'perspective'] as const) {
      const context = {...neutral, turn_cue, turn_style:'wit' as const};
      const reply = companionPrompt({}, context, {mode, recentMessages:[{role:'user', content:'보고서 열어봤으니까 오늘 일 다 한 거 맞지?'}]});
      assert.match(reply, /"playful_reply":true/);
      assert.ok(reply.includes(here['가볍게 받아칠 때']));
      const live = companionPrompt({}, context, {mode, liveHistory:recentMessages});
      assert.doesNotMatch(live, /"playful_reply":/);
      assert.ok(!live.includes(here['가볍게 받아칠 때']));
    }
  }
});

test('먼저 건넬 수 있는 장난은 이번 수다에만 적용하고 공통 원칙은 휴대용 파일에도 남긴다', () => {
  const recentMessages = [{role:'user' as const, content:'회의를 줄이자고 회의를 잡았어'}];
  const rule = here['먼저 한마디가 떠오를 때'];
  assert.ok(portablePrompt().includes(rule));
  for (const mode of ['chat', 'voice'] as const) {
    const context = {...emptyContext(), turn_cue:'perspective' as const, turn_style:'situational_wit' as const};
    const reply = companionPrompt({}, context, {mode, recentMessages});
    assert.ok(reply.includes(rule));
    assert.ok(!reply.includes(here['가볍게 받아칠 때']));
    assert.match(reply, /"playful_reply":true/);
    const live = companionPrompt({}, context, {mode, liveHistory:recentMessages});
    assert.doesNotMatch(live, /"playful_reply":/);
    assert.ok(!live.includes(rule));
    for (const guard of [{skipped_question:true}, {motive_discussed:true}, {asks_experience:true}, {turn_cue:'listen'}] as const) {
      const text = companionPrompt({}, {...context, ...guard}, {mode, recentMessages});
      assert.ok(!text.includes(rule));
      assert.match(text, /"playful_reply":false/);
    }
  }
});

test('경청과 종료, 넘긴 질문, 직접 회상은 장난이나 새 소재보다 우선한다', () => {
  for (const mode of ['chat', 'voice'] as const) {
    const recentMessages = [{role:'user' as const, content:'응 그랬어'}];
    const playful = { ...emptyContext(), turn_style:'wit' as const, next_subject:'후보 문구' };
    for (const turn_cue of ['holding', 'close', 'listen', 'decline'] as const) {
      const text = companionPrompt({}, {...playful, turn_cue}, {mode, recentMessages});
      assert.ok(!text.includes(here['가볍게 받아칠 때']));
      assert.doesNotMatch(text, /후보 문구/);
    }
    const response = companionPrompt({}, {...playful, turn_cue:'perspective'}, {mode, recentMessages});
    assert.ok(response.includes(here['가볍게 받아칠 때']));
    assert.match(response, /"turn_cue":"perspective"/);
    assert.doesNotMatch(response, /후보 문구/);
    const skipped = companionPrompt({}, {...playful, turn_cue:'story', open_detail:'후보 단서',
      skipped_question:true}, {mode, recentMessages});
    assert.ok(skipped.includes(here['상대가 질문을 넘겼을 때']));
    assert.ok(!skipped.includes(here['가볍게 받아칠 때']));
    assert.doesNotMatch(skipped, /후보 단서|후보 문구/);
    const plain = companionPrompt({}, {...playful, turn_style:'plain', turn_cue:'perspective',
      tone_guidance:'이전 농담을 반복'}, {mode, recentMessages});
    assert.ok(plain.includes(here['농담을 건넨 다음']));
    assert.ok(!plain.includes(here['가볍게 받아칠 때']));
    assert.doesNotMatch(plain, /이전 농담을 반복/);
    const serious = companionPrompt({}, {...playful, turn_style:'serious', turn_cue:'story',
      skipped_question:true, open_detail:'후보 단서'}, {mode, recentMessages});
    assert.ok(serious.includes(here['힘든 기색이 있을 때']));
    assert.ok(serious.includes(here['상대가 질문을 넘겼을 때']));
    assert.ok(!serious.includes(here['새 단서에 반응할 때']));
    assert.doesNotMatch(serious, /후보 단서|후보 문구/);
    const recall = companionPrompt({}, {...playful, turn_cue:'perspective'}, {mode, previousMessages: recentMessages,
      recentMessages:[{role:'user', content:'아까 얘기한 거 기억해?'}]});
    assert.ok(!recall.includes(here['가볍게 받아칠 때']));
    assert.ok(!recall.includes(here['네 생각을 보탤 때']));
    assert.ok(!companionPrompt({}, playful, {mode, liveHistory:recentMessages}).includes(here['가볍게 받아칠 때']));
  }
});

test('고정 대화에는 사용자와 Here의 발화가 번갈아 나오고 검토 기준이 있다', () => {
  const fixed = [...exchanges, ...dialogue, ...humor];
  assert.equal(new Set(fixed.map(e => e.id)).size, fixed.length);
  for (const {id, turns, review} of fixed) {
    assert.ok(id && review && turns.length % 2 === 1 && turns.every(s => s.trim()));
  }
  assert.ok(exchanges.every(x => x.turns.length >= 3));
  for (const id of ['follow-detail', 'take-turn', 'not-done', 'ending']) {
    assert.ok(exchanges.some(e => e.id === id));
  }
});

test('연속 대화 시나리오의 시간 경계와 출처 요청을 실제 입력으로 구분한다', () => {
  assert.equal(new Set(scenarios.map(s => s.id)).size, scenarios.length);
  for (const flow of scenarios) {
    assert.ok(flow.turns.length > 1 && flow.review);
    assert.equal(Boolean(flow.searchFixture), flow.id === 'prompt-search');
    let at = Date.UTC(2026, 0, 1, 3);
    const timeline: { role: 'user' | 'assistant'; content: string; at: number }[] = [];
    const turns: { content: string; gapMinutes?: number }[] = flow.turns;
    for (const [index, turn] of turns.entries()) {
      const gap = turn.gapMinutes ?? 0;
      at += gap * 60_000;
      timeline.push({ role: 'user', content: turn.content, at });
      const { messages, previousMessages, gapMinutes } = chatRequestContext(timeline);
      const prompt = companionPrompt({}, emptyContext(), { mode: 'chat', recentMessages: messages, previousMessages, gapMinutes });
      if (flow.id === 'prompt-search') assert.equal(wantsSources(turn.content), index > 0);
      if (gap === 1440) {
        assert.equal(messages.length, 1);
        assert.equal(gapMinutes, 1440);
        assert.ok(!prompt.includes(flow.turns[0].content));
      }
      if (flow.id === 'prompt-recall' && index === flow.turns.length - 1) assert.ok(prompt.includes(flow.turns[0].content));
      timeline.push({ role: 'assistant', content: '응', at });
    }
  }
});
