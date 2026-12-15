import { requireMember } from '@/features/auth/member-auth';
import { readSmallJson, JsonRequestError } from '@/lib/request-json';
import { reportError } from '@/lib/error-report';
import { after } from 'next/server';
export async function POST(request: Request) {
  const access = await requireMember(request);
  if (access.response) return access.response;
  try {
    const body = await readSmallJson(request, 3000, 1024) as { callId?: unknown };
    if (typeof body.callId !== 'string' || !/^[a-f0-9-]{36}$/i.test(body.callId)) return Response.json({ error: 'invalid_call' }, { status: 400 });
    const { data, error } = await access.supabase.rpc('request_voice_close', { p_id: body.callId }).abortSignal(AbortSignal.timeout(3000));
    if (error) throw Error('close_request_failed');
    return Response.json({ requested: data === true }, { headers: { 'Cache-Control': 'no-store' } });
  } catch (e) {
    // 종료 요청이 안 되면 감시자가 끊을 때까지 과금된다.
    if (!(e instanceof JsonRequestError)) after(() => reportError(access.supabase, 'voice.close', e));
    return Response.json({ error: 'voice_close_unavailable' }, { status: 503, headers: { 'Cache-Control': 'no-store' } });
  }
}
