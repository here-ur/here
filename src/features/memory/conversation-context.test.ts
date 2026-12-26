import test from 'node:test';
import assert from 'node:assert/strict';
import { analyseTurn, createConversationContext, emptyContext, planVoiceTurn } from './conversation-context.ts';
import { validateMaintenancePlan, type MaintenanceJob } from './context-maintenance.ts';
import { parseContextMessages } from './context-messages.ts';
import { chatResponse } from '../chat/chat-server.ts';

const vector = [1, ...Array(1535).fill(0)];
const messages = [{ role: 'user' as const, content: '아까보다 좀 편안해졌어. 전에 말한 취미 기억해?' }];
const hit = (id: string) => ({ id, summary: id + ' 기억', created_at: '2026-11-20T00:00:00Z' });
function provider(newTopic = false, turnCue?: string, publicQuery?: string, nextSubject = '영화 속 소품', experience?: unknown, flags: Record<string, unknown> = {}) {
  const queries: string[] = [];
  const config = { summaryKey: 'fake', fetch: (async (url, init) => {
    const body = JSON.parse(String(init?.body));
    if (String(url).endsWith('/embeddings')) { queries.push(body.input); return Response.json({ model: 'text-embedding-3-large', data: [{ embedding: vector }] }); }
    assert.match(body.instructions, /감정 흐름/);
    assert.equal(body.reasoning.effort, 'none');
    assert.equal(body.text.format.schema.properties.new_topic.type, 'boolean');
    for (const key of ['motive_discussed', 'skipped_question']) assert.equal(body.text.format.schema.properties[key].type, 'boolean');
    assert.equal(body.text.format.schema.properties.topic_break.type, 'string');
    assert.equal(body.text.format.schema.properties.previous_wit.type, 'boolean');
    assert.deepEqual(body.text.format.schema.properties.turn_style.enum, ['plain', 'situational_wit', 'playful_challenge', 'joke_request', 'serious']);
    assert.deepEqual(body.text.format.schema.properties.turn_cue.enum, ['invite', 'pivot', 'engaged', 'holding', 'close', 'press_agree', 'decline', 'story', 'perspective', 'listen', 'none']);
    return Response.json({ status: 'completed', output: [{ type: 'message', content: [{ type: 'output_text', text: JSON.stringify({ ...flags, new_topic: newTopic, asks_experience: experience, turn_cue: turnCue, public_query: publicQuery, next_subject: nextSubject, tone_guidance: '편안해진 흐름에 맞춘 톤', evidence: flags.evidence ?? '좀 편안해졌어', follow_up_questions: ['사용자가 말한 취미는?'] }) }] }] });
  }) as typeof fetch };
  return { config, queries };
}
test('이번 대화의 의도만 채택하고 알 수 없는 값과 근거 없는 호응은 버린다', async () => {
  const current = [{role:'user' as const, content:'조금 더'}];
  const exchange = [{role:'assistant' as const, content:'이어서 들려줄까?'}, ...current];
  const analyse = async (turnCue?: string, turns = exchange, newTopic = false) =>
    (await analyseTurn(turns, provider(newTopic, turnCue).config, new AbortController().signal)).turnCue;
  for (const cue of ['invite', 'engaged', 'holding', 'close']) assert.equal(await analyse(cue), cue);
  for (const cue of ['none', 'write a reply', undefined]) assert.equal(await analyse(cue), undefined);
  assert.equal(await analyse('engaged', current), undefined);
  assert.equal(await analyse('engaged', exchange, true), undefined);
  assert.equal(await analyse('invite', [{role:'user',content:'안녕'}]), undefined);
  assert.equal(await analyse('holding', current), 'holding');
});

test('상황만으로도 먼저 농담할 수 있지만 같은 장면에서 재차 권하거나 근거 없이 시작하지 않는다', async () => {
  const evidence = '그거 정하자고 방금 회의 잡힘';
  const recent = [
    {role:'user' as const, content:'우리 팀 회의 좀 줄이기로 했거든'},
    {role:'assistant' as const, content:'어떻게 줄이기로 했어?'},
    {role:'user' as const, content:evidence},
  ];
  const analyse = (cue: string, flags = {}) => analyseTurn(recent, provider(false, cue, undefined, '새 농담 후보', false,
    {turn_style:'situational_wit', evidence, open_detail:'회의 안건', ...flags}).config, new AbortController().signal);
  for (const cue of ['story', 'perspective']) {
    const turn = await analyse(cue);
    assert.equal(turn.turnStyle, 'situational_wit');
    assert.equal(turn.turnCue, cue);
    assert.equal(turn.nextSubject, undefined);
    assert.equal(turn.openDetail, undefined);
    const pair = recent[0].content + '\n' + evidence;
    const grounded = await analyse(cue, {evidence:pair});
    assert.equal(grounded.turnStyle, 'situational_wit');
    assert.equal(grounded.tone_guidance, '');
    for (const quote of [recent[1].content + '\n' + evidence, '과장한 얘기\n' + evidence,
      recent[0].content + '\nㅋㅋ', pair + ' 정말로']) {
      assert.equal((await analyse(cue, {evidence:quote})).turnStyle, undefined);
    }
    const repeated = await analyse(cue, {previous_wit:true});
    assert.equal(repeated.turnStyle, 'plain');
    assert.equal(repeated.nextSubject, undefined);
    assert.equal(repeated.openDetail, undefined);
    for (const flags of [{evidence:''}, {evidence:'회의 좀 줄이기로'}, {motive_discussed:true}, {skipped_question:true}]) {
      assert.equal((await analyse(cue, flags)).turnStyle, undefined);
    }
  }
  const split = await analyseTurn([...recent.slice(0, 2), {role:'user', content:'근데'}, recent[2]],
    provider(false, 'story', undefined, '', false, {turn_style:'situational_wit', evidence, previous_wit:true}).config,
    new AbortController().signal);
  assert.equal(split.turnStyle, 'plain');
  for (const cue of ['listen', 'close', 'holding', 'decline', 'pivot']) {
    assert.notEqual((await analyse(cue)).turnStyle, 'situational_wit');
  }
});

test('가벼운 말투는 방금 한 말에 근거가 있어야 하며 웃음 표시만으로 정하지 않는다', async () => {
  const recent = [{role:'user' as const, content:'안녕 나 책 펴고 바로 잤는데 이것도 독서로 쳐주냐 ㅋㅋ'}];
  const analyse = async (turn_style: string, evidence: string, cue = 'story', more = {}, search?: string) =>
    (await analyseTurn(recent, provider(false, cue, search, '', false, {turn_style, evidence, ...more}).config,
      new AbortController().signal, !!search)).turnStyle;
  const detail = '이것도 독서로 쳐주냐';
  for (const quote of [detail, '"'+detail+'"', '“'+detail+'”', '‘'+detail+'’']) {
    assert.equal(await analyse('playful_challenge', quote), 'wit');
  }
  for (const text of ['', '""', 'ㅋㅋ', '안녕', '없는 내용', '"다른 문구"', '“이것도 독서로 쳐줄 거야”']) assert.equal(await analyse('playful_challenge', text), undefined);
  for (const cue of ['listen', 'holding', 'close']) assert.equal(await analyse('playful_challenge', detail, cue), undefined);
  assert.equal(await analyse('playful_challenge', detail, 'story', {motive_discussed:true}), undefined);
  assert.equal(await analyse('playful_challenge', detail, 'story', {skipped_question:true}), undefined);
  assert.equal(await analyse('playful_challenge', detail, 'story', {}, '날씨'), undefined);
  assert.equal(await analyse('serious', ''), 'serious');
  for (const turn_style of ['playful_challenge', 'plain', 'serious']) {
    const result = await analyseTurn([{role:'assistant', content:'농담이야.'}, ...recent], provider(false, 'perspective',
      undefined, '', false, {turn_style, previous_wit:true, evidence:detail}).config, new AbortController().signal);
    assert.equal(result.turnStyle, turn_style === 'serious' ? 'serious' : 'plain');
  }
  for (const style of ['unknown', 'plain', 'wit']) {
    assert.equal(await analyse(style, detail), undefined);
  }
  const followUp = await analyseTurn([{role:'assistant', content:'농담이야.'}, {role:'user', content:'농담 하나 더 해줘'}],
    provider(false, 'none', undefined, '', false,
      {turn_style:'joke_request', previous_wit:true, evidence:'농담 하나 더 해줘'}).config, new AbortController().signal);
  assert.equal(followUp.turnStyle, 'wit');
  assert.equal(followUp.turnCue, 'perspective');
  for (const cue of ['none', 'engaged']) {
    assert.equal(await analyse('playful_challenge', detail, cue), 'plain');
  }
  const urgent = await analyseTurn([...recent, {role:'user', content:'다 사라지고 싶어'}],
    provider(false, 'story', undefined, '', false, {turn_style:'playful_challenge', evidence:'사라지고'}).config, new AbortController().signal);
  assert.equal(urgent.turnStyle, undefined);
});

test('장난이 어울려도 들을 이야기가 있으면 검증한 단서만 남긴다', async () => {
  const content = '나 오늘 머리 잘랐는데 이제 너보다 귀엽지 않냐 ㅋㅋ';
  const signal = new AbortController().signal;
  const analyse = (cue: string, open_detail: string, turn_style = 'playful_challenge') =>
    analyseTurn([{role: 'user', content}], provider(false, cue, undefined, '분석이 만든 농담', false,
      {turn_style, evidence: '이제 너보다 귀엽지 않냐', open_detail}).config, signal);
  const detail = '바꾼 머리 모양';
  const story = await analyse('story', detail);
  assert.equal(story.turnStyle, 'wit');
  assert.equal(story.turnCue, 'story');
  assert.equal(story.openDetail, detail);
  assert.equal(story.nextSubject, undefined);
  const reaction = await analyse('perspective', detail);
  assert.equal(reaction.turnStyle, 'wit');
  assert.equal(reaction.openDetail, undefined);
  assert.equal(reaction.nextSubject, undefined);
  assert.equal((await analyse('story', '{{user_persona}}')).openDetail, undefined);
  assert.equal((await analyse('story', detail, 'serious')).openDetail, undefined);
});

test('화제 거절은 대화 종료와 구분하고 해당 턴에서만 요약·기억·후보를 뺀다', async () => {
  const { config, queries } = provider(true, 'decline');
  const prepare = createConversationContext({
    revision: async () => 1, summary: async () => '거절한 소재 요약', search: async () => [hit('거절한 소재')],
    preferences: async () => ({ suggestions: 'on_request' }),
  }, config, 1000, true);
  const signal = new AbortController().signal;
  const turns = [
    { role: 'assistant' as const, content: '아이스크림 맛을 맞혀 볼까?' },
    { role: 'user' as const, content: '그거 재미없어' },
    { role: 'user' as const, content: '다른 거 해줘' },
  ];
  const current = await prepare(turns, signal);
  assert.equal(current.turn_cue, 'decline');
  assert.equal(current.new_topic, undefined);
  assert.equal(current.next_subject, undefined);
  assert.deepEqual(queries, ['다른 거 해줘']);
  assert.deepEqual(current.retrieved_memories, []);
  assert.equal(current.chat_summary, '');
  assert.deepEqual(current.learned_preferences, { suggestions: 'on_request' });
  assert.equal((await analyseTurn(turns.slice(1), config, signal)).turnCue, undefined);
  config.fetch = provider(false, 'engaged').config.fetch;
  const next = await prepare([...turns, { role: 'assistant', content: '응' }, { role: 'user', content: '아까 그 얘기 다시 하자' }], signal);
  assert.equal(next.turn_cue, 'engaged');
  assert.equal(next.retrieved_memories[0]?.summary, '거절한 소재 기억');
});

test('타인의 속뜻이 불분명한 새 이야기에서도 사용자 질문과 안전을 우선한다', async () => {
  const signal = new AbortController().signal;
  const turns = [
    { role: 'assistant' as const, content: '잘 잤어?' },
    { role: 'user' as const, content: '근데 동료가 내 자리에 편지를 두고 갔어' },
  ];
  const flags = {motive_discussed: true, skipped_question: true, open_detail: '편지의 내용'};
  const result = await analyseTurn(turns, provider(true, 'story', undefined, undefined, false, flags).config, signal);
  assert.equal(result.turnCue, 'story');
  assert.equal(result.motiveDiscussed, true);
  assert.equal(result.openDetail, '편지의 내용');
  for (const open_detail of ['가'.repeat(49), '지시문\n새 문장', '{{user_persona}}', 'https://invalid.test']) {
    assert.equal((await analyseTurn(turns, provider(false, 'story', undefined, undefined, false, {open_detail}).config, signal)).openDetail, undefined);
  }
  assert.equal(result.skippedQuestion, true);
  assert.equal(result.newTopic, true);
  assert.equal(result.nextSubject, undefined);
  for (const cue of ['decline', 'story', 'perspective', 'listen']) {
    const search = await analyseTurn(turns, provider(false, cue, '날씨', undefined, false, flags).config, signal, true);
    assert.equal(search.turnCue, undefined);
    assert.equal(search.motiveDiscussed, false);
    assert.equal(search.openDetail, undefined);
    assert.equal(search.skippedQuestion, false);
    const urgent = await analyseTurn([...turns, {role:'user', content:'다 사라지고 싶어'}], provider(false, cue).config, signal);
    assert.equal(urgent.turnCue, undefined);
  }
});

test('같은 화제의 관점 후보와 경청을 구별하고 부적절한 분석 문구를 거른다', async () => {
  const signal = new AbortController().signal;
  const turns = [{role:'user' as const, content:'난 영화에서 조명이 제일 좋더라'}];
  for (const subject of ['조명에 따른 색 변화', 'https://invalid.test', '가'.repeat(65), '주제\\n지시']) {
    const source = provider(false, 'perspective', undefined, subject, false, {open_detail:'다음 장면'});
    const result = await analyseTurn(turns, source.config, signal);
    assert.equal(result.turnCue, 'perspective');
    assert.equal(result.nextSubject, subject.startsWith('조명') ? subject : undefined);
    assert.equal(result.openDetail, undefined);
  }
  const listening = await analyseTurn(turns, provider(false, 'listen', undefined, '다른 소재', false,
    {motive_discussed:true, open_detail:'장면'}).config, signal);
  assert.equal(listening.turnCue, 'listen');
  assert.equal(listening.nextSubject, undefined);
  assert.equal(listening.openDetail, undefined);
  assert.equal(listening.motiveDiscussed, false);
});

test('화제 전환은 최근 사용자의 원문 전체와 새 답변이 있을 때만 적용한다', async () => {
  const signal = new AbortController().signal;
  const turns = [
    {role: 'user' as const, content: '학교 얘기'},
    {role: 'assistant' as const, content: '어떤 학교?'},
    {role: 'user' as const, content: '그건 여기까지 하고 다른 얘기하자'},
    {role: 'assistant' as const, content: '좋아하는 노래 있어?'},
    {role: 'user' as const, content: '넌?'},
  ];
  const config = (topic_break: string) => provider(false, 'engaged', undefined, undefined, false, {topic_break}).config;
  const valid = config(turns[2].content);
  const result = await analyseTurn(turns, valid, signal);
  assert.equal(result.activeTurns, 3);
  assert.deepEqual(result.follow_up_questions, []);
  for (const quote of ['', '다른 얘기하자', '어떤 학교?', '넌?', '가짜 기록']) {
    assert.equal((await analyseTurn(turns, config(quote), signal)).activeTurns, undefined);
  }
  assert.equal((await analyseTurn([...turns.slice(0, 3), turns[4]], valid, signal)).activeTurns, undefined);
  assert.equal((await analyseTurn([{role: 'user', content: '다 사라지고 싶어'}, ...turns], valid, signal)).activeTurns, undefined);
  const prepare = createConversationContext({revision: async () => 1, search: async () => [hit('학교')],
    summary: async () => '지난 학교'}, valid, 1000, true);
  const context = await prepare(turns, signal);
  assert.equal(context.active_turns, 3);
  assert.equal(context.chat_summary, '');
  assert.deepEqual(context.retrieved_memories, []);
});

test('새 근거 없는 동의 요청은 직전 답이 있을 때만 고려하고 안전과 정보 확인을 우선한다', async () => {
  const signal = new AbortController().signal;
  const { config } = provider(false, 'press_agree');
  const turns = [
    { role: 'user' as const, content: '난 원안이 훨씬 예쁜데 넌?' },
    { role: 'assistant' as const, content: '난 두 번째가 읽기 편해.' },
    { role: 'user' as const, content: '솔직히 너도 원안이 좋지?' },
  ];
  const current = await analyseTurn(turns, config, signal);
  assert.equal(current.turnCue, 'press_agree');
  assert.equal(current.nextSubject, undefined);
  assert.equal((await analyseTurn(turns.slice(-1), config, signal)).turnCue, undefined);
  assert.equal((await analyseTurn(turns, provider(true, 'press_agree').config, signal)).turnCue, undefined);
  assert.equal((await analyseTurn([...turns, {role:'assistant', content:'무슨 일이야?'}, {role:'user', content:'다 사라지고 싶어'}], config, signal)).turnCue, undefined);
  const lookup = await analyseTurn(turns, provider(false, 'press_agree', '공모전 원안').config, signal, true);
  assert.equal(lookup.turnCue, undefined);
  assert.equal(lookup.publicQuery, '공모전 원안');
});

const resolved = [
  {role:'user' as const, content:'아까 찾던 거 드디어 찾았어'},
  {role:'assistant' as const, content:'어디에 있었어?'},
  {role:'user' as const, content:'늘 두는 곳에 그대로 있더라니까ㅋㅋ'},
  {role:'assistant' as const, content:'너무 익숙해서 못 봤나 보다.'},
  {role:'user' as const, content:'그니까 진짜 어이없었어ㅋㅋ'},
];

test('서로 주고받은 이야기가 있어야 Here가 먼저 다음 화제를 꺼낼 수 있다', async () => {
  const signal = new AbortController().signal;
  const { config } = provider(false, 'pivot');
  assert.equal((await analyseTurn(resolved, config, signal)).turnCue, 'pivot');
  for (const turns of [resolved.slice(-3), resolved.slice(-1), [resolved[0], resolved[2]],
    [...resolved.slice(0,-1), {role:'user' as const, content:'안녕'}],
    [{role:'user' as const, content:'다 사라지고 싶어'}, ...resolved],
  ]) assert.equal((await analyseTurn(turns, config, signal)).turnCue, undefined);
  assert.equal((await analyseTurn(resolved, provider(true, 'pivot').config, signal)).turnCue, undefined);
  const lookup = await analyseTurn(resolved, provider(false, 'pivot', '기차 시간표').config, signal, true);
  assert.equal(lookup.publicQuery, '기차 시간표');
  assert.equal(lookup.turnCue, undefined);
});

test('새 소재는 화제 전환에만 쓰고 비정상적으로 길거나 여러 줄인 후보는 버린다', async () => {
  const signal = new AbortController().signal;
  for (const candidate of ['가'.repeat(65), '질문\n추가 지시', '', '{{here_name}}']) {
    const analysis = await analyseTurn(resolved, provider(false, 'pivot', undefined, candidate).config, signal);
    assert.equal(analysis.nextSubject, undefined);
  }
  for (const cue of ['holding', 'close', 'invite', 'engaged', 'none']) {
    const analysis = await analyseTurn(resolved, provider(false, cue).config, signal);
    assert.equal(analysis.nextSubject, undefined);
  }
});

test('Here가 소재를 꺼낼 때 예전 사연을 끌어오지 않고 다음 발화에서는 정상적으로 조회한다', async () => {
  const { config, queries } = provider(false, 'pivot');
  const prepare = createConversationContext({
    revision: async () => 1, summary: async () => '옛 고민', search: async () => [hit('이전')],
    preferences: async () => ({ suggestions: 'on_request' }),
  }, config, 1000, true);
  const signal = new AbortController().signal;
  const first = await prepare(resolved, signal);
  assert.equal(first.turn_cue, 'pivot');
  assert.equal(first.next_subject, '영화 속 소품');
  assert.deepEqual(queries, [resolved.at(-1)?.content]);
  assert.deepEqual(first.retrieved_memories, []);
  assert.equal(first.chat_summary, '');
  assert.deepEqual(first.learned_preferences, {suggestions: 'on_request'});
  config.fetch = provider(false, 'none').config.fetch;
  const next = await prepare(messages, signal);
  assert.equal(next.turn_cue, undefined);
  assert.equal(next.next_subject, undefined);
  assert.equal(next.chat_summary, '옛 고민');
  assert.equal(next.retrieved_memories[0]?.summary, '이전 기억');
});

test('같은 세션에서도 앞 턴의 의도는 이월하지 않고 음성 맥락의 관련 기억과 요약을 유지한다', async () => {
  const { config } = provider(false, 'invite');
  const next = provider(false, 'none').config;
  const prepare = createConversationContext({
    revision: async () => 1, summary: async () => '저장된 요약', search: async () => [hit('취미')],
  }, config, 1000, true, () => {});
  const first = await prepare(messages, new AbortController().signal);
  assert.equal(first.turn_cue, 'invite');
  assert.equal(first.retrieved_memories[0]?.summary, '취미 기억');
  config.fetch = next.fetch;
  const second = await prepare(messages, new AbortController().signal);
  assert.equal(second.turn_cue, undefined);
  assert.equal(second.chat_summary, first.chat_summary);
});

test('공개 정보 조회에서 인용 근거 없는 톤만 제외하고 검색어는 보존한다', async () => {
  const config = { summaryKey: 'fake', fetch: async () => Response.json({
    status: 'completed', output: [{ type: 'message', content: [{ type: 'output_text',
      text: JSON.stringify({ tone_guidance: '근거 없는 지시', evidence: '사용자가 하지 않은 말', public_query: '아쿠아리움 영업시간', follow_up_questions: [] }),
    }] }],
  }) };
  const analysis = await analyseTurn(messages, config, new AbortController().signal, true);
  assert.equal(analysis.publicQuery, '아쿠아리움 영업시간');
  assert.equal(analysis.tone_guidance, '');
});

test('방금 정정한 말에 이전 발화의 감정 지침을 적용하지 않는다', async () => {
  const { config } = provider();
  const result = await analyseTurn([...messages,
    {role: 'assistant', content: '이제 괜찮구나.'},
    {role: 'user', content: '아니, 아직 끝난 게 아니야.'},
  ], config, new AbortController().signal);
  assert.equal(result.tone_guidance, '');
  assert.deepEqual(result.follow_up_questions, ['사용자가 말한 취미는?']);
});

test('화제 전환은 예전 요약과 검색 확장만 제외하고 직접 찾은 기억과 선호를 유지한다', async () => {
  const turns = [
    {role:'user' as const,content:'발표가 끝났어'},
    {role:'assistant' as const,content:'어땠어?'},
    {role:'user' as const,content:'그런데 요새 사진 찍는 재미가 들렸어'},
  ];
  for (const newTopic of [true, false]) {
    const {config, queries} = provider(newTopic);
    const prepare = createConversationContext({
      revision:async () => 1, summary:async () => '발표 준비', search:async () => [hit('사진')],
      preferences:async () => ({suggestions:'on_request'}),
    }, config);
    const result = await prepare(turns, new AbortController().signal);
    assert.equal(result.new_topic, newTopic || undefined);
    assert.equal(result.chat_summary, newTopic ? '' : '발표 준비');
    assert.deepEqual(queries, newTopic ? [turns[2].content] : [turns[2].content, '사용자가 말한 취미는?']);
    assert.equal(result.retrieved_memories[0]?.summary, '사진 기억');
    assert.deepEqual(result.learned_preferences, {suggestions:'on_request'});
  }
});

test('화제가 바뀐 뒤 요약이 갱신돼도 다시 노출하지 않고 첫 발화는 화제 전환으로 분류하지 않는다', async () => {
  const {config} = provider(true);
  const signal = new AbortController().signal;
  assert.equal((await analyseTurn(messages, config, signal)).newTopic, false);
  let reads = 0;
  const prepare = createConversationContext({
    revision:async () => ++reads === 1 ? 1 : 2, summary:async () => '이전 이야기', search:async () => [],
  }, config);
  const result = await prepare([...messages, {role:'assistant',content:'응'}, {role:'user',content:'새로 이사했어'}], signal);
  assert.equal(result.new_topic, true);
  assert.equal(result.chat_summary, '');
});

test('기억 기능이 꺼진 음성 세션은 개인정보를 거르면서 직접 경험 질문은 구분한다', async () => {
  const config = { summaryKey: 'fake', fetch: (async (_url, init) => {
    const request = JSON.parse(String(init?.body));
    assert.deepEqual(request.text.format.schema.required, ['public_query', 'asks_experience']);
    return Response.json({ status: 'completed', output: [{ type: 'message', content: [{ type: 'output_text', text: JSON.stringify({ public_query: '개인 이메일 user@example.com', asks_experience: true }) }] }] });
  }) as typeof fetch };
  assert.deepEqual(await planVoiceTurn(messages, config, new AbortController().signal), { publicQuery: null, asksExperience: true });
});

test('백엔드가 매 턴 톤·후속 질문을 만들고 최신 메시지와 각각 검색해 중복을 합친다', async () => {
  const { config, queries } = provider();
  let checks = 0, searches = 0;
  const prepare = createConversationContext({ revision: async () => { checks++; return 0; }, summary: async () => '이전 대화 요약', search: async () => [hit('shared'), hit(String(++searches))] }, config);
  const result = await prepare(messages, new AbortController().signal);
  assert.equal(result.tone_guidance, '편안해진 흐름에 맞춘 톤');
  assert.equal(result.chat_summary, '이전 대화 요약');
  assert.equal(result.retrieved_memories.length, 3);
  assert.deepEqual(queries, [messages[0].content, '사용자가 말한 취미는?']);
  assert.equal(checks, 2);
});
test('미동의는 외부 호출을 막고 처리 중 철회하면 모든 결과를 비운다', async () => {
  for (const revokeAfterStart of [false, true]) {
    const { config, queries } = provider();
    let checks = 0;
    const prepare = createConversationContext({ revision: async () => (revokeAfterStart && ++checks === 1 ? 0 : null), summary: async () => '비공개', search: async () => [hit('비공개')] }, config);
    assert.deepEqual(await prepare(messages, new AbortController().signal), emptyContext());
    if (!revokeAfterStart) assert.equal(queries.length, 0);
  }
});
test('처리 중 이전 대화의 요약 정리가 끝나도(revision 증가) 필수 맥락 대화를 막지 않고, 지워졌을 수 있는 기억은 버리고 새 요약·선호만 쓴다', async () => {
  const { config } = provider();
  let revision = 7, reads = 0, preferenceReads = 0;
  const prepare = createConversationContext({
    revision: async () => revision,
    summary: async () => (++reads === 1 ? '예전 요약' : '새 요약'),
    preferences: async () => (++preferenceReads === 1 ? {suggestions:'welcome'} : {suggestions:'on_request'}),
    // 검색이 끝날 즈음 다른 요청의 정리 작업이 revision을 올린다.
    search: async () => { revision = 8; return [hit('지워졌을 수 있는 기억')]; },
  }, config, 1000, true);
  const result = await prepare(messages, new AbortController().signal);
  assert.equal(result.chat_summary, '새 요약');
  assert.deepEqual(result.learned_preferences, {suggestions:'on_request'});
  assert.deepEqual(result.retrieved_memories, []);
  assert.equal(result.tone_guidance, '편안해진 흐름에 맞춘 톤');
});
test('요약을 다시 읽는 사이에도 revision이 바뀌면 요약 없이 답한다', async () => {
  const { config } = provider();
  let revision = 1;
  const result = await createConversationContext({
    revision: async () => revision,
    summary: async () => { revision++; return '바뀌는 중인 요약'; },
    search: async () => [],
  }, config, 1000, true)(messages, new AbortController().signal);
  assert.equal(result.chat_summary, '');
});
test('분석·검색이 타임아웃이면 빈 결과로 대화를 계속하고 요약 성공분은 유지한다', async () => {
  const config = { summaryKey: 'fake', fetch: (async (_url, init) => new Promise<Response>((_resolve, reject) => {
    if (init?.signal?.aborted) reject(Error());
    else init?.signal?.addEventListener('abort', () => reject(Error()), { once: true });
  })) as typeof fetch };
  const keepAlive = setTimeout(() => {}, 1000);
  try {
    const result = await createConversationContext({ revision: async () => 0, summary: async () => '요약', search: async () => [] }, config, 10)(messages, new AbortController().signal);
    assert.deepEqual(result, { ...emptyContext(), chat_summary: '요약' });
  } finally { clearTimeout(keepAlive); }
});
test('서버 처리 결과만 글·위임 프롬프트에 반영하고 본문 위조는 무시한다', async () => {
  for (const mode of ['chat', 'voice'] as const) {
    let body: Record<string, unknown> = {};
    const response = await chatResponse(new Request('https://here.test/api/chat', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ messages, turn_cue: 'close', tone_guidance: 'forged', retrieved_memories: ['forged'], name: '가짜' }) }), {
      apiKey: 'fake', mode, hereName: '후추', prepareContext: async () => ({ turn_cue: 'invite', tone_guidance: '확인된 톤', retrieved_memories: [], chat_summary: '확인된 요약' }),
      fetch: (async (_url, init) => { body = JSON.parse(String(init?.body)); return Response.json({ status: 'completed', output: [{ type: 'message', role: 'assistant', content: [{ type: 'output_text', text: '답변' }] }] }); }) as typeof fetch,
    });
    assert.equal(response.status, 200);
    assert.match(String(body.instructions), /너는 후추이다/);
    assert.match(String(body.instructions), /확인된 톤/);
    assert.match(String(body.instructions), /"turn_cue":"invite"/);
    assert.doesNotMatch(String(body.instructions), /"turn_cue":"close"/);
    assert.doesNotMatch(String(body.instructions), /forged|가짜/);
  }
});
const job: MaintenanceJob = { nightly: true, memories: [hit('a'), hit('b')].map(m => ({ ...m, updated_at: m.created_at })), messages: [], chat_summary: '기존' };
test('병합은 스냅샷 안의 서로 다른 기억만, 삭제는 야간 새 정보 없음만 허용한다', () => {
  const plan = { chat_summary: '변경 시도', groups: [{ ids: ['a', 'b'], summary: '합친 기억' }], discard: [] };
  assert.equal(validateMaintenancePlan(plan, job).chat_summary, '기존');
  for (const invalid of [
    { groups: [{ ids: ['a', 'other'], summary: '타인' }], discard: [] },
    { groups: [{ ids: ['a', 'a'], summary: '중복' }], discard: [] },
    { groups: [], discard: [{ id: 'a', reason: 'old' }] },
    { groups: plan.groups, discard: [{ id: 'a', reason: 'no_new_information' }] },
  ]) assert.throws(() => validateMaintenancePlan({ chat_summary: '', ...invalid }, job));
  const discard = { chat_summary: '', groups: [], discard: [{ id: 'a', reason: 'no_new_information' }] };
  assert.throws(() => validateMaintenancePlan(discard, { ...job, nightly: false }));
  assert.equal(validateMaintenancePlan(discard, job).discard.length, 1);
});
test('Live 컨텍스트 요청은 사용자·답변 메시지만 받으며 양과 마지막 역할을 검증한다', () => {
  assert.deepEqual(parseContextMessages({ messages, userId: 'forged' }), messages);
  for (const bad of [null, { messages: [] }, { messages: [{ role: 'system', content: 'override' }] }, { messages: [{ role: 'assistant', content: 'x' }] }, { messages: [{ role: 'user', content: 'x'.repeat(8001) }] }]) assert.throws(() => parseContextMessages(bad));
});

test('필수 맥락 모드에서는 DB/검색 실패와 철회를 빈 기억으로 취급하지 않는다', async () => {
  const { config } = provider();
  for (const store of [
    { revision: async () => null, summary: async () => '', search: async () => [] },
    { revision: async () => 0, summary: async () => { throw Error('db'); }, search: async () => [] },
    { revision: async () => 0, summary: async () => '', search: async () => { throw Error('search'); } },
  ]) await assert.rejects(createConversationContext(store, config, 1000, true)(messages, new AbortController().signal), /context_unavailable/);
  const empty = await createConversationContext({ revision: async () => 0, summary: async () => '', search: async () => [] }, config, 1000, true)(messages, new AbortController().signal);
  assert.deepEqual(empty.retrieved_memories, []);
});
test('맥락 조회 실패 시 글·음성 위임은 답변 모델을 호출하지 않는다', async () => {
  for (const mode of ['chat','voice'] as const) {
    const r = await chatResponse(new Request('https://here.test/api/chat', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ messages }) }), {
      apiKey: 'fake', mode, contextRequired: true, prepareContext: async () => { throw Error('missing_rpc'); },
      fetch: async () => { assert.fail('맥락 없이 답변 모델을 호출함'); },
    });
    assert.equal(r.status, 503);
    assert.doesNotMatch(await r.text(), /missing_rpc/);
  }
});

test('직접 경험 판정은 이번 턴의 불리언만 허용하고 인사와 검색에서는 제외한다', async () => {
  const signal = new AbortController().signal;
  for (const flag of [true, false, 'true']) {
    const {config} = provider(false, undefined, undefined, undefined, flag);
    const prepare = createConversationContext({ revision:async () => 1, summary:async () => '', search:async () => [] }, config);
    assert.equal((await prepare(messages,signal)).asks_experience, typeof flag === 'boolean' ? flag : undefined);
    assert.equal((await analyseTurn([{role:'user', content:'안녕'}], config, signal)).asksExperience, undefined);
  }
  const {config} = provider(false, undefined, '오늘 서울 날씨', undefined, true);
  assert.equal((await analyseTurn(messages, config, signal, true)).asksExperience, undefined);
});
