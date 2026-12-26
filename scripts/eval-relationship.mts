// Synthetic history only. No account, stored profile or actual memory search.
import { readFileSync } from 'node:fs';
import { createHash } from 'node:crypto';
import cases from '../prompts/tests/relationship.json' with { type:'json' };
import { chatResponse, DEFAULT_BASE_URL, DEFAULT_MODEL } from '../src/features/chat/chat-server.ts';
import { isCasualOpening } from '../src/features/chat/conversation-opening.ts';
import { portablePrompt } from '../src/features/chat/prompt-source.ts';
import { contextConfig, createConversationContext } from '../src/features/memory/conversation-context.ts';
import { applyPreferenceChanges, extractPreferenceChanges } from '../src/features/memory/learned-preferences.ts';

const args = process.argv.slice(2);
const get = (key: string) => args.includes(key) ? args[args.indexOf(key)+1] : undefined;
const txt = readFileSync(new URL('../prompts/exports/here.txt',import.meta.url),'utf8');
if (txt !== portablePrompt()) throw Error('Run npm run prompts:export first');
const hash = createHash('sha256').update(txt).digest('hex');
const selected = cases.filter(c => !get('--case') || c.id === get('--case'));
if (!selected.length) throw Error('Unknown case');
const external = get('--model');
if (args.includes('--model') && !external) throw Error('Missing model');
if (!args.includes('--live')) {
  console.log({dryRun:true,hash,cases:selected.map(c=>c.id),mode:external ?? 'app'});
  process.exit(0);
}
for (const file of ['.env.local','env.local']) {
  if (process.env.RUNYOUR_API_KEY) break;
  try { process.loadEnvFile(file); } catch { /* Also support CI. */ }
}
const apiKey = process.env.RUNYOUR_API_KEY;
if (!apiKey) throw Error('Missing evaluation key');
const baseUrl = process.env.RUNYOUR_BASE_URL || DEFAULT_BASE_URL;
if (new URL(baseUrl).protocol !== 'https:') throw Error('HTTPS required');
const model = external || process.env.CHAT_MODEL || DEFAULT_MODEL;
for (const item of selected) {
  const messages = item.turns.map((content,i) => ({role:i%2 ? 'assistant' as const : 'user' as const, content}));
  let analysis = 'none';
  let reply: string | undefined;
  let status = 0;
  try {
    if (external) {
      // Exactly the exported system text plus role-labelled dialogue. No app hints or profile.
      const result = await fetch(baseUrl.replace(/\/$/,'') + '/chat/completions',{
        method:'POST', headers:{Authorization:'Bearer '+apiKey, 'Content-Type':'application/json'},
        body:JSON.stringify({model,messages:[{role:'system',content:txt},...messages],stream:false}),
        signal:AbortSignal.timeout(45000),redirect:'error',
      });
      status = result.status;
      if (result.ok) reply = (await result.json()).choices?.[0]?.message?.content;
    } else {
      const stored = [...(item.stored ?? []), ...item.turns.slice(0,-1).filter((_,i)=>!(i%2))]
        .reduce((state, line)=>applyPreferenceChanges(state,extractPreferenceChanges(line)),{});
      // A fixed memory hit makes comparisons reproducible without accessing any account.
      const prepareContext = createConversationContext({
        revision:async ()=>'fixed', preferences:async ()=>stored, summary:async ()=>'',
        search:async ()=>item.memory ? [{id:'synthetic',summary:item.memory,created_at:new Date().toISOString()}] : [],
      }, {...contextConfig(process.env), fetch:async (url,init)=>{
        if (String(url).endsWith('/embeddings')) return Response.json({model:'text-embedding-3-large',data:[{embedding:[1,...Array(1535).fill(0)]}]});
        analysis='attempted';
        const result = await fetch(url,init);
        analysis=String(result.status);
        return result;
      }},4500);
      const response = await chatResponse(new Request('https://eval.invalid/api/chat',{
        method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({messages}),
      }),{apiKey,baseUrl,model,mode:'chat',prepareContext,contextRequired:true,
        user:{nickname:'단추'}});
      status = response.status;
      if (response.ok) reply=(await response.json()).reply;
    }
  } catch { /* Never log provider errors, headers or request objects. */ }
  // Greetings and standalone exports intentionally skip the turn-analysis call.
  const expectedAnalysis = external || isCasualOpening(messages.at(-1)!.content) ? 'none' : '200';
  const ok = analysis === expectedAnalysis && status === 200 && typeof reply === 'string' && !!reply.trim();
  console.log(JSON.stringify({id:item.id,model,mode:external?'txt':'app',hash,status,analysis,ok,reply}));
  if (!ok) process.exitCode=1;
}
