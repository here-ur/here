import assert from 'node:assert/strict';
import test from 'node:test';
import { longFlows, respond, reviewReplies } from '../../scripts/long-conversations.mts';
import { chatRequestContext } from '../features/chat/chat-request-context.ts';

test('긴 대화 시나리오가 실제 대화창의 기록 한도와 다음 날 경계를 모두 통과한다', () => {
  assert.equal(new Set(longFlows.map(f => f.id)).size, longFlows.length);
  for (const flow of longFlows) {
    assert.ok(flow.turns.length >= 30 && flow.turns.length <= 50);
    const timeline: { role: 'user' | 'assistant'; content: string; at: number }[] = [];
    let at = Date.UTC(2026, 0, 1, 3);
    let reachedLimit = false;
    let crossedDay = false;
    for (const turn of flow.turns) {
      at += (turn.gapMinutes ?? 0) * 60_000;
      timeline.push({ role: 'user', content: respond(turn, timeline.at(-1)?.content), at });
      const { messages, previousMessages, gapMinutes } = chatRequestContext(timeline);
      assert.ok(messages.length + (previousMessages?.length ?? 0) <= 60);
      if (messages.length === 60) reachedLimit = true;
      if (gapMinutes === 1440) {
        assert.equal(messages.length, 1);
        assert.ok(previousMessages?.length);
        crossedDay = true;
      }
      timeline.push({ role: 'assistant', content: '응', at });
    }
    assert.ok(reachedLimit && crossedDay, flow.id);
  }
});

test('바로 직전 실제 답변으로 다음 발화를 선택하고 내용을 그대로 복사하지 않는다', () => {
  const turn = {content: '내가 계속 얘기할게', branch: {matches: /[?？]/, content: '응, 그랬어'}};
  assert.equal(respond(turn), turn.content);
  assert.equal(respond(turn, '그랬어?'), turn.branch.content);
  assert.equal(respond(turn, '알겠어'), turn.content);
});

test('반복 후보는 직전 두 답과 공통인 여덟 글자부터 한 번씩만 기록한다', () => {
  const repeated = '다음 주 화요일 오후';
  const sample = [repeated + '?', '그랬어？', '다음주, 화요일 오후?', '응?', '음', '아', repeated];
  assert.deepEqual(reviewReplies(sample), {
    turns: 7, repeats: [3], questions: [1, 2, 3, 4], questionRuns: [1],
  });
  assert.deepEqual(reviewReplies(['가나다라마바사', '가나다라마바사.']).repeats, []);
});
