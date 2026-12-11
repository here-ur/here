import { accountOnboardingAnswers, accountCompanionName, accountUserChoices } from "./account-profile.ts";
import type { Answers } from "../../lib/onboarding.ts";
import { requestSupabase } from "../../lib/supabase.ts";
import type { SupabaseClient } from "@supabase/supabase-js";
import { reportError } from "../../lib/error-report.ts";

type Allowed = { hereName?: string; onboardingAnswers: Answers; user: { nickname?: unknown; style?: unknown }; userId: string; supabase: SupabaseClient; response?: never };
type Denied = { userId?: never; response: Response };

export async function requireMember(request: Request, clientForToken = requestSupabase): Promise<Allowed | Denied> {
  const deny = (error: string, status: number): Denied => ({ response: Response.json({ error }, { status, headers: { "Cache-Control": "no-store" } }) });
  const header = request.headers.get("authorization") ?? "";
  const token = /^Bearer (\S+)$/i.exec(header)?.[1];
  if (!token || token.length > 8192) return deny("로그인이 필요해요.", 401);

  let client: SupabaseClient | null | undefined;
  try {
    const supabase = clientForToken(token);
    client = supabase;
    if (!supabase) return deny("로그인 설정이 아직 준비되지 않았어요.", 503);

    const { data: auth, error: authError } = await supabase.auth.getUser(token);
    if (authError && (!authError.status || authError.status === 429 || authError.status >= 500)) { await reportError(supabase, "auth.member", authError); return deny("로그인 상태를 확인하지 못했어요. 잠시 뒤 다시 시도해 주세요.", 503); }
    if (authError || !auth.user) return deny("로그인이 만료됐어요. 다시 로그인해 주세요.", 401);

    const { data: member, error: memberError } = await supabase
      .from("members")
      .select("*") // withdrawn_at(0025)이 아직 없는 DB에서도 깨지지 않게 열 이름을 고르지 않는다(본인 행만 읽힌다)
      .eq("user_id", auth.user.id)
      .abortSignal(AbortSignal.any([request.signal, AbortSignal.timeout(5000)]))
      .maybeSingle();
    if (memberError) { await reportError(supabase, "auth.member", memberError); return deny("계정 상태를 확인하지 못했어요.", 503); }
    if (!member || member.user_id !== auth.user.id) return deny("회원가입을 완료한 뒤 이용해 주세요.", 403);
    // 탈퇴하면 세션을 모두 지우지만, 이미 발급된 접근 토큰이 남아 있어도 쓰지 못하게 한다.
    if (member.withdrawn_at) return deny("탈퇴한 계정이에요.", 403);
    return { userId: auth.user.id, supabase, onboardingAnswers: accountOnboardingAnswers(auth.user.user_metadata), hereName: accountCompanionName(auth.user.user_metadata), user: accountUserChoices(auth.user.user_metadata) };
  } catch (e) { await reportError(client, "auth.member", e); return deny("계정 상태를 확인하지 못했어요. 잠시 뒤 다시 시도해 주세요.", 503); }
}
