import test from 'node:test';
import assert from 'node:assert/strict';
import type { HistoryMessage } from '../memory/conversation-history.ts';
import { livePreferenceTurns } from './live-preference-turns.ts';

const preference = '앞으로 먼저 제안해 줘.';
function turn(id: number, content = preference): HistoryMessage {
  return {id:String(id), role:'user', at:id, content};
}
const latest = '회의할 때 자꾸 말이 끊겨.';

test('현재 통화에서 완료한 명시 변경만 보내고, 저장 확인 뒤에는 즉시 제외한다', () => {
  const changing = turn(1);
  const feedback = turn(2, '먼저 추천하니까 부담스러웠어.');
  const otherCall = turn(3);
  const forget = turn(4, '추천 선호는 잊어줘.');
  const assistant = {...turn(5), role:'assistant'} as const;
  let queue = [{id:'batch',messages:[changing, feedback, otherCall, forget, assistant]}];
  let reads = 0;
  const lookup = () => { reads++; return queue; };
  const call = livePreferenceTurns(lookup);
  for (const m of [changing, feedback, forget, assistant]) call.record(m);
  assert.deepEqual(call.pending('안녕~'), []);
  assert.deepEqual(call.pending('뭐해?'), []);
  assert.equal(reads, 0);
  assert.deepEqual(call.pending(latest), [changing, forget].map(({id, at, content}) => ({id, at, content})));
  assert.deepEqual(livePreferenceTurns(lookup).pending(latest), []);
  queue = [];
  assert.deepEqual(call.pending(latest), []);
});

test('최근 명시 발화 16개·총 24000자, 중복 아이디를 제외하고 원문과 순서를 유지한다', () => {
  const turns = Array.from({length:19}, (_, id) => turn(id));
  const batches = [{id:'call', messages:turns}];
  const call = livePreferenceTurns(() => batches);
  for (const row of turns) call.record(row);
  batches.push({id:'duplicate', messages:[turns[18]]});
  assert.deepEqual(call.pending(latest).map(row => row.id), turns.slice(-16).map(row => row.id));

  const long = Array.from({length:5}, (_, id) => turn(id, preference.padEnd(7500, ' ')));
  const bounded = livePreferenceTurns(() => [{id:'large', messages:long}]);
  for (const row of long) bounded.record(row);
  assert.deepEqual(bounded.pending(latest), long.slice(-3).map(({id, at, content}) => ({id, at, content})));
});

test('저장 대기 중 인사에는 거리감 관련 정정만 남긴다', () => {
  const messages = [turn(1), turn(2,'존댓말로 해주세요'), turn(3,'그 대화 방식 선호는 잊어줘')];
  const call = livePreferenceTurns(() => [{id:'batch', messages}]);
  messages.forEach(row=>call.record(row));
  assert.deepEqual(call.pending('안녕').map(m=>m.id), ['2','3']);
});
