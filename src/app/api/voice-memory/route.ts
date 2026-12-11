import { after } from "next/server";
import { requireMember } from "@/features/auth/member-auth";
import { requireMemoryConsent } from "@/features/memory/memory-access";
import { createMemoryService, memoryEnabled } from "@/features/memory/memory";
import { supabaseMemoryStore } from "@/features/memory/memory-store";
import { voiceMemoryResponse } from "@/features/voice/voice-memory-server";
import { requireApiQuota } from "@/lib/api-quota";
import { contextConfig } from '@/features/memory/conversation-context';
import { processContextMaintenance } from '@/features/memory/context-maintenance';
import { requireCipher } from '@/lib/conversation-cipher';
import { reportError, isServerFailure } from '@/lib/error-report';

export const maxDuration = 120;

export async function POST(request: Request) {
  const access = await requireMember(request);
  if (access.response) return access.response;
  if (!memoryEnabled(process.env)) return Response.json({ error: "음성 기억 기능이 열리지 않았어요." }, { status: 404, headers: { "Cache-Control": "no-store" } });
  const consentError = await requireMemoryConsent(access.supabase);
  if (consentError) return consentError;
  const quotaError = await requireApiQuota(access.supabase, "voice_memory");
  if (quotaError) return quotaError;
  const guard = requireCipher(access.userId);
  if (guard.response) { after(() => reportError(access.supabase, 'cipher.keys', guard.error)); return guard.response; }
  const memory = createMemoryService(supabaseMemoryStore(access.supabase, guard.cipher), {
    summaryKey: process.env.RUNYOUR_API_KEY || "",
    summaryBaseUrl: process.env.RUNYOUR_BASE_URL, summaryModel: process.env.MEMORY_SUMMARY_MODEL,
  });
  const response = await voiceMemoryResponse(request, {
    recall: memory.recall,
    schedule: (messages, sourceId) => after(async () => { await memory.remember(messages, sourceId); await processContextMaintenance(access.supabase, contextConfig(process.env)); }),
    checkConsent: () => requireMemoryConsent(access.supabase),
  });
  if (isServerFailure(response.status)) after(() => reportError(access.supabase, 'voice.memory', { status: response.status }));
  return response;
}
