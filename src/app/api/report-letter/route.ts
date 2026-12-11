import { reportLetterResponse } from "@/features/report/report-letter-server";
import { LETTER_READY } from "@/features/report/report-letter";
import { requireMember } from "@/features/auth/member-auth";
import { requireMemoryConsent } from "@/features/memory/memory-access";
import { requireApiQuota } from "@/lib/api-quota";
import { reportError, isServerFailure } from "@/lib/error-report";

export const maxDuration = 120;

// 리포트의 편지는 글 대화와 같은 Runyour 설정·chat 할당량을 쓴다. 기억은 읽지도 저장하지도 않고, 편지도 서버에 남기지 않는다.
export async function POST(request: Request) {
  // 편지는 아직 준비 중이라 닫아 둔다. 화면도 요청하지 않는다(lib/report-letter.ts의 LETTER_READY).
  if (!LETTER_READY) return Response.json({ error: "편지 기능은 준비 중이에요." }, { status: 404, headers: { "Cache-Control": "no-store" } });
  const access = await requireMember(request);
  if (access.response) return access.response;
  const consentError = await requireMemoryConsent(access.supabase);
  if (consentError) return consentError;
  const quotaError = await requireApiQuota(access.supabase, "chat");
  if (quotaError) return quotaError;
  // 앱은 실패해도 조용히 6시간 뒤 다시 시도하므로, 기록이 없으면 편지 기능이 멈춰도 모른다.
  return reportLetterResponse(request, {
    hereName: access.hereName,
    apiKey: process.env.RUNYOUR_API_KEY,
    baseUrl: process.env.RUNYOUR_BASE_URL,
    model: process.env.CHAT_MODEL,
  }).then(async (response) => {
    if (isServerFailure(response.status)) await reportError(access.supabase, "report.letter", { status: response.status });
    return response;
  });
}
