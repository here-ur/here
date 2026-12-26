import assert from 'node:assert/strict';
import { test } from 'node:test';
import { mergeChatHistory } from './chat-context.ts';
import { chatRequestContext } from './chat-request-context.ts';
import type { Msg } from '../../lib/log.ts';

const row = (role: Msg['role'], content: string, at?: number): Msg => ({role, content, at});
const minute = 60_000;
const contents = (messages?: {content: string}[]) => messages?.map(message => message.content);

test('자정에 이어진 짧은 대화는 살리고 같은 날 네 시간 쉰 뒤에는 이전 기록으로 옮긴다', () => {
  const old = new Date(2026, 11, 9, 20, 0).getTime();
  const late = new Date(2026, 11, 9, 23, 59).getTime();
  const hi = new Date(2026, 11, 10, 0, 1).getTime();
  const timeline = [row('user', '내일 발표야', old), row('user', '아직 깨어 있어?', late), row('user', '응', hi)];
  const ongoing = chatRequestContext(timeline);
  assert.deepEqual(contents(ongoing.messages), timeline.map(row => row.content));
  assert.deepEqual(ongoing.previousMessages, []);
  assert.equal(ongoing.gapMinutes, 2);
  const resumed = chatRequestContext([...timeline, row('user', '안녕', hi + 240 * minute)]);
  assert.deepEqual(contents(resumed.messages), ['안녕']);
  assert.deepEqual(contents(resumed.previousMessages), timeline.map(row => row.content));
});

test('시간이 없는 예전 메시지도 보존하고 중복은 저장된 시각을 사용한다', () => {
  const old = 1_000_000;
  const untimed = {...row('assistant', '시각이 없는 인사'), id: 'local'};
  const duplicate = {...row('user', '오래된 얘기'), id: 'server'};
  const saved = {...duplicate, at: old};
  const latest = row('user', '[lip smack');
  const messages = [...mergeChatHistory([saved], [untimed, duplicate]), latest];
  const dated = chatRequestContext(messages, old + 250 * minute);
  assert.deepEqual(contents(dated.previousMessages), [untimed.content, duplicate.content]);
  assert.deepEqual(contents(dated.messages), ['[lip smack']);
  assert.equal(dated.gapMinutes, 250);
  const noTimes = chatRequestContext([untimed, latest]);
  assert.deepEqual(contents(noTimes.messages), [untimed.content, latest.content]);
  assert.equal(noTimes.gapMinutes, undefined);
});

test('새 대화를 먼저 시작한 어시스턴트도 현재 대화에 남긴다', () => {
  const last = 1_000_000;
  const start = last + 600 * minute;
  const timeline = [row('user', '어제 얘기', last), row('assistant', '왔어?', start), row('user', '응', start + minute)];
  const context = chatRequestContext(timeline);
  assert.deepEqual(contents(context.previousMessages), ['어제 얘기']);
  assert.deepEqual(contents(context.messages), ['왔어?', '응']);
});

test('현재와 이전 메시지는 하나의 개수와 길이 한도를 같이 쓴다', () => {
  const current = row('user', '오늘', 600 * minute);
  const many = Array.from({length:70}, (_,i) => row('user', '이전' + i, i));
  const byCount = chatRequestContext([...many, current]);
  assert.deepEqual(contents(byCount.messages), ['오늘']);
  assert.equal(byCount.previousMessages?.length, 59);
  assert.equal(byCount.previousMessages?.[0].content, '이전11');
  const long = Array.from({length:12}, (_,i) => row('user', String(i%10).repeat(7500), i));
  const byCharacters = chatRequestContext([...long, current]);
  assert.equal(byCharacters.previousMessages?.length, 7);
  assert.deepEqual(contents(byCharacters.messages), ['오늘']);
});
