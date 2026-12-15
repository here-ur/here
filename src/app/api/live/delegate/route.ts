import { requireActiveVoice } from '@/features/voice/voice-quota';
import { chatResponse } from "@/features/chat/chat-server";
import { requireMember } from "@/features/auth/member-auth";
import { requireMemoryConsent } from "@/features/memory/memory-access";
import { requireApiQuota } from "@/lib/api-quota";
import { memberWebSearch } from "@/features/chat/web-search";
import { contextConfig, contextStore, createConversationContext } from '@/features/memory/conversation-context';
import { memoryEnabled } from '@/features/memory/memory';
import { requireCipher } from '@/lib/conversation-cipher';
import { reportError, isServerFailure, reportingFailures } from '@/lib/error-report';
import { after } from 'next/server';

export const maxDuration = 120;

export async function POST(request: Request) {
  const access = await requireMember(request);
  if (access.response) return access.response;
  const consent = await requireMemoryConsent(access.supabase);
  if (consent) return consent;
  const active = await requireActiveVoice(access.supabase, request.headers.get('x-here-voice-call'));
  if (active) return active;
  const quota = await requireApiQuota(access.supabase, "chat");
  if (quota) return quota;
  let prepareContext;
  if (memoryEnabled(process.env)) {
    const guard = requireCipher(access.userId);
    if (guard.response) { after(() => reportError(access.supabase, 'cipher.keys', guard.error)); return guard.response; }
    prepareContext = reportingFailures(createConversationContext(contextStore(access.supabase, guard.cipher), contextConfig(process.env), 4500, true),
      e => after(() => reportError(access.supabase, 'live.context', e)));
  }
  const apiKey = process.env.RUNYOUR_API_KEY;
  const response = await chatResponse(request, {
    onboardingAnswers: access.onboardingAnswers,
    hereName: access.hereName,
    user: access.user,
    prepareContext,
    contextRequired: Boolean(prepareContext),
    mode: "voice",
    search: memberWebSearch(access.supabase, apiKey),
    apiKey,
    baseUrl: process.env.RUNYOUR_BASE_URL,
    model: process.env.CHAT_MODEL,
  });
  if (isServerFailure(response.status)) after(() => reportError(access.supabase, 'live.delegate', { status: response.status }));
  return response;
}
