import { refreshActivityDays } from '@/features/memory/account-activity-server';
import { after } from 'next/server';
import { requireMember } from '@/features/auth/member-auth';
import { memoryEnabled } from '@/features/memory/memory';
import { readSmallJson, JsonRequestError } from '@/lib/request-json';
import { HISTORY_DISABLED_CODE, HISTORY_PAGE_SIZE, isUuid, parseHistoryBatch, type HistoryBatch } from '@/features/memory/conversation-history';
import { processConversationMemories } from '@/features/memory/conversation-memory';
import { requireApiQuota } from '@/lib/api-quota';
import { requireCipher, type UserCipher } from '@/lib/conversation-cipher';
import { reportError } from '@/lib/error-report';
export const maxDuration=120;
const json=(body:object,status=200)=>Response.json(body,{status,headers:{'Cache-Control':'no-store'}});
async function accessFor(request:Request) {
  const access=await requireMember(request);
  if(access.response) return access;
  if(!memoryEnabled(process.env)) return {response:json({error:'대화 기록을 아직 사용할 수 없어요.',code:HISTORY_DISABLED_CODE},404)};
  const {data,error}=await access.supabase.rpc('conversation_is_enabled').abortSignal(AbortSignal.timeout(5000));
  if(error) return {response:json({error:'기록 설정을 확인하지 못했어요.'},503)};
  if(!data) return {response:json({error:'변경된 개인정보 이용 동의를 확인해 주세요.',code:'consent_required'},403)};
  const guard=requireCipher(access.userId); if(guard.response) { after(()=>reportError(access.supabase,'cipher.keys',guard.error)); return guard; }
  return {...access,cipher:guard.cipher as UserCipher};
}
function schedule(client: import('@supabase/supabase-js').SupabaseClient, cipher: UserCipher) {
  after(async()=>{ await Promise.allSettled([refreshActivityDays(client,cipher).catch(e=>reportError(client,'activity.refresh',e)),processConversationMemories(client,{summaryKey:process.env.RUNYOUR_API_KEY||'',summaryBaseUrl:process.env.RUNYOUR_BASE_URL,summaryModel:process.env.MEMORY_SUMMARY_MODEL})]); });
}
export async function GET(request:Request) {
  let client: import('@supabase/supabase-js').SupabaseClient | undefined;
  try {
    const access=await accessFor(request); if(access.response) return access.response;
    client=access.supabase;
    const q=new URL(request.url).searchParams; const at=q.get('before'); const id=q.get('id');
    if((at || id) && (!at || !id || !isUuid(id) || !Number.isFinite(Date.parse(at)))) return json({error:'기록 위치를 확인해 주세요.'},400);
    const {data,error}=await access.supabase.rpc('list_conversation_messages',{p_before:at,p_id:id,p_limit:HISTORY_PAGE_SIZE+1}).abortSignal(AbortSignal.timeout(8000));
    if(error || !Array.isArray(data)) throw new Error('history_failed');
    const page=data.slice(0,HISTORY_PAGE_SIZE); const last=page.at(-1);
    schedule(access.supabase,access.cipher);
    return json({messages:page.reverse().map(m=>({id:m.id,role:m.role,content:access.cipher.decryptContent(m.content,m.content_key_version??0),at:Date.parse(m.created_at)})),cursor:data.length>HISTORY_PAGE_SIZE?{at:last.created_at,id:last.id}:null});
  } catch(e) {after(()=>reportError(client,'conversations.load',e)); return json({error:'이전 대화를 불러오지 못했어요. 다시 시도해 주세요.'},503);}
}
export async function POST(request:Request) {
  let client: import('@supabase/supabase-js').SupabaseClient | undefined;
  try {
    const access=await accessFor(request); if(access.response) return access.response;
    client=access.supabase;
    const quota=await requireApiQuota(access.supabase,'voice_memory'); if(quota) return quota;
    let batch: HistoryBatch; try {batch=parseHistoryBatch(await readSmallJson(request,5000,100000));} catch(e) {if(e instanceof JsonRequestError) throw e; return json({error:'대화 기록 형식을 확인해 주세요.'},400);}
    const stored=access.cipher.encryptBatch(batch.messages.map(m=>({id:m.id,role:m.role,content:m.content,at:new Date(m.at).toISOString()})));
    const {data,error}=await access.supabase.rpc('save_conversation_batch',{p_id:batch.id,p_messages:stored.messages,p_fingerprint:stored.fingerprint}).abortSignal(AbortSignal.timeout(8000));
    if(error || data!==true) {after(()=>reportError(access.supabase,'conversations.save',error??{code:'rejected'},{messages:batch.messages.length})); return json({error:'대화 기록을 저장하지 못했어요.'},503);}
    schedule(access.supabase,access.cipher); return json({saved:true});
  } catch(e) {if(e instanceof JsonRequestError) return json({error:e.message},e.status); after(()=>reportError(client,'conversations.save',e)); return json({error:'대화 기록을 저장하지 못했어요.'},503);}
}
