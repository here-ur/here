import assert from 'node:assert/strict';
import test from 'node:test';
import { chatResponse } from '../features/chat/chat-server.ts';
import { createConversationContext, emptyContext } from '../features/memory/conversation-context.ts';
import { applyPreferenceChanges, extractPreferenceChanges, type LearnedPreferences } from '../features/memory/learned-preferences.ts';
import { liveSessionRequest } from '../features/voice/live-session.ts';

function preferencesIn(instructions: string): LearnedPreferences {
  const persona = instructions.match(/\n사용자 정보\n([^\n]+)\n/);
  assert.ok(persona, '모델에 전달하는 사용자 정보가 있어야 한다');
  return JSON.parse(persona[1]).learned_preferences ?? {};
}

function afterUtterance(existing: LearnedPreferences, text: string) {
  return applyPreferenceChanges(existing, extractPreferenceChanges(text));
}

function prepareContext(learned: LearnedPreferences) {
  return createConversationContext({
    revision: async () => '1', summary: async () => '', search: async () => [],
    preferences: async () => learned,
  }, {
    summaryKey: 'local-test-credential',
    fetch: async (url) => {
      if (String(url).endsWith('/embeddings')) {
        return Response.json({model:'text-embedding-3-large', data:[{embedding:[1, ...Array(1535).fill(0)]}]});
      }
      return Response.json({status:'completed', output:[{type:'message', content:[{
        type:'output_text', text:JSON.stringify({tone_guidance:'', evidence:'', follow_up_questions:[]}),
      }]}]});
    },
  }, 4500, true);
}

// Capture the actual provider request. The canned response just completes the HTTP exchange.
async function replyInput(text: string, learned: LearnedPreferences, mode: 'chat' | 'voice') {
  let instructions = '';
  const messages = [{role:'user', content:text}];
  const route = mode === 'voice' ? '/api/live/delegate' : '/api/chat';
  const result = await chatResponse(new Request('http://localhost' + route, {
    method:'POST', headers:{'Content-Type':'application/json'}, body:JSON.stringify({messages}),
  }), {
    apiKey:'local-test-credential', mode,
    prepareContext: prepareContext(learned),
    fetch: async (_url, init) => {
      const body = JSON.parse(String(init?.body));
      instructions = body.instructions;
      assert.deepEqual(body.input, messages);
      assert.equal(body.reasoning.effort, mode === 'voice' ? 'low' : 'medium');
      return Response.json({id:'test', status:'completed', output:[{
        type:'message', role:'assistant', status:'completed', content:[{type:'output_text', text:'테스트 응답'}],
      }]});
    },
  });
  assert.equal(result.status, 200);
  return preferencesIn(instructions);
}

async function checkReplyInputs(text: string, learned: LearnedPreferences, expected: LearnedPreferences) {
  for (const mode of ['chat', 'voice'] as const) {
    assert.deepEqual(await replyInput(text, learned, mode), expected, mode);
  }
}

function voiceInput(learned: LearnedPreferences) {
  // Start a fresh call without replaying the original preference statement.
  const live = liveSessionRequest({sdp:'v=0'}, undefined, undefined, {}, {...emptyContext(), learned_preferences:learned});
  const preferences = preferencesIn(live.session.instructions);
  return preferences;
}

test('다음 채팅·음성 요청에 지속 선호만 전달하고, 일회 요청·이후 정정·삭제를 구분한다', async () => {
  let learned = afterUtterance({}, '오늘은 그냥 들어줘.');
  assert.deepEqual(voiceInput(learned), {});

  learned = afterUtterance(learned, '평소에는 해결책부터 말해 주는 것보다 내 얘기를 먼저 들어주는 게 좋아.');
  assert.deepEqual(voiceInput(learned), {support:'listen_first'});
  const exception = '오늘은 예외야. 다음 회의에서 해 볼 방법 하나만 알려줘.';
  await checkReplyInputs(exception, learned, {support:'listen_first'});
  learned = afterUtterance(learned, exception);
  await checkReplyInputs('오늘은 발표하다가 말문이 막혔어.', learned, {support:'listen_first'});

  const correction = '생각이 바뀌었어. 앞으로는 내가 고민을 말하면 먼저 방법 하나를 제안해 줘.';
  await checkReplyInputs(correction, learned, {support:'advice_welcome'});
  assert.deepEqual(learned, {support:'listen_first'});
  learned = afterUtterance(learned, correction);
  assert.deepEqual(afterUtterance(learned, correction), learned);
  learned = afterUtterance(learned, '친구가 앞으로는 먼저 들어 달래.');
  assert.deepEqual(voiceInput(learned), {support:'advice_welcome'});
  await checkReplyInputs('요즘 회의만 끝나면 진이 빠져.', learned, {support:'advice_welcome'});

  await checkReplyInputs('그 대화 방식 선호는 잊어줘.', learned, {});
  learned = afterUtterance(learned, '그 대화 방식 선호는 잊어줘.');
  assert.deepEqual(voiceInput(learned), {});
  await checkReplyInputs('팀에서 내 말이 자꾸 잘려.', learned, {});
});

test('추천 선호를 지우면 조언·경청 선호는 두 음성 프로토콜과 채팅 입력에 남는다', async () => {
  let learned = afterUtterance({support:'listen_first'}, '앞으로는 내가 부탁할 때만 추천해 줘.');
  assert.deepEqual(voiceInput(learned), {support:'listen_first', suggestions:'on_request'});
  learned = afterUtterance(learned, '추천에 대한 선호는 잊어줘.');
  assert.deepEqual(voiceInput(learned), {support:'listen_first'});
  await checkReplyInputs('산책하러 갈까 고민 중이야.', learned, {support:'listen_first'});
});

test('통화 시작 시 읽은 선호를 인사나 단순 안부의 개별 요청에는 첨부하지 않는다', async () => {
  const learned = {support:'advice_welcome', suggestions:'welcome'} as const;
  assert.deepEqual(voiceInput(learned), learned);
  for (const content of ['안녕!', '지금 뭐 해?']) {
    await checkReplyInputs(content, learned, {});
    const facts = await prepareContext(learned)([{role:'user', content}], new AbortController().signal);
    assert.equal(facts.learned_preferences, undefined);
  }
});

test('말투·호칭·농담 경계는 새 대화 첫인사와 음성에서도 유지하고 재허락한 영역만 푼다', async () => {
  const style = {speech:'polite', address:'omit', humor:'off'} as const;
  const learned = afterUtterance({support:'listen_first'}, '존댓말로 해 주세요. 제 이름으로 부르지 마세요. 농담하지 마세요.');
  assert.deepEqual(learned, {...style, support:'listen_first'});
  assert.deepEqual(voiceInput(learned), learned);
  await checkReplyInputs('안녕', learned, style);
  await checkReplyInputs('지금 뭐 해?', learned, style);
  await checkReplyInputs('말 놓자', learned, {...learned,speech:'casual'});
  assert.deepEqual(afterUtterance(learned, '오늘만 반말해 줘.'), learned);
  const casual = afterUtterance(learned, '반말로 해줘, 이름 불러도 돼');
  await checkReplyInputs('ㅎㅇ', casual, {speech:'casual',humor:'off'});
  await checkReplyInputs('이제 농담해도 돼.', casual, {support:'listen_first',speech:'casual'});
  assert.deepEqual(afterUtterance(casual, '대화 방식 선호 잊어줘'), {});
});

test('인사에는 말투만 조회하고 요약·기억 검색·분석은 실행하지 않는다', async () => {
  const calls: string[] = [];
  const prepare = createConversationContext({
    revision:async () => '1', summary:async () => { calls.push('summary'); return '사적인 일'; },
    search:async () => { calls.push('search'); return []; },
    preferences:async () => ({speech:'polite', suggestions:'welcome'}),
  }, {summaryKey:'local',fetch:async () => {calls.push('provider'); throw Error('unexpected');}});
  const result = await prepare([{role:'user',content:'안녕하세요'}], AbortSignal.timeout(1000));
  assert.deepEqual(calls, []);
  assert.deepEqual(result, {...emptyContext(), learned_preferences:{speech:'polite'}});
});
