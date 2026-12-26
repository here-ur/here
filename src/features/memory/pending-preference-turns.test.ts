import assert from 'node:assert/strict';
import test from 'node:test';
import { chatResponse } from '../chat/chat-server.ts';
import { emptyContext } from './conversation-context.ts';
import { parsePendingPreferenceTurns } from './context-messages.ts';

const id = 'aaaaaaaa-aaaa-8fff-aaaa-aaaaaaaaaaaa';
const now = Date.now();
const row = {id, at: now, content:'앞으로는 내가 부탁할 때만 추천해 줘.'};

test('저장 대기 발화의 순서·기한·크기를 검증하고 임의 속성은 제거한다', () => {
  const parse = (rows: unknown) => parsePendingPreferenceTurns({pendingPreferenceTurns:rows}, now);
  const older = {...row,id:'bbbbbbbb-bbbb-8fff-aaaa-aaaaaaaaaaaa', at:now-40};
  assert.deepEqual(parse([{...row,id:id.toUpperCase(),learned_preferences:{support:'advice_welcome'}},older]), [older,row]);
  assert.deepEqual(parse([{...row,at:now-31*86400000},{...older,at:now+600000}]), []);
  assert.equal(parsePendingPreferenceTurns({}), undefined);
  for (const value of [null, [row,row], [{...row,at:'1'}], [{...row,id:'x'}], [{...row,content:' '}],
    [{...row,content:'가'.repeat(8001)}], Array(17).fill(row),
    Array.from({length:4}, (_,i) => ({...row,id:id.replace(/^./,String(i)),content:'가'.repeat(7000)}))]) {
    assert.throws(() => parse(value));
  }
});

test('음성 위임은 서버가 분류할 대기 발화만 전달하고, 채팅은 이 부가 필드를 무시한다', async () => {
  for (const mode of ['voice','chat'] as const) {
    let seen: unknown, input: unknown;
    const messages = [{role:'user',content:'주말에 뭐 하지?'}];
    const response = await chatResponse(new Request('https://here.test', {method:'POST',headers:{'Content-Type':'application/json'},
      body:JSON.stringify({messages, pendingPreferenceTurns:[{...row, forged:true}]})}), {
      apiKey:'fixture', mode, prepareContext:async (_messages,_signal,pending) => {seen=pending;return emptyContext();},
      fetch: async (_url,init) => {
        input = JSON.parse(String(init?.body)).input;
        return Response.json({id:'test',status:'completed',output:[{type:'message',role:'assistant',status:'completed',content:[{type:'output_text',text:'테스트'}]}]});
      },
    });
    assert.equal(response.status,200);
    assert.deepEqual(seen,mode === 'voice' ? [row] : undefined);
    assert.deepEqual(input,messages);
  }
});
