"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { setLocalOwner } from "@/lib/local-scope";
import { isApiConfigured } from "@/lib/api-url";
import { browserLogin } from "@/lib/login-session";
import { checkEntry, type Entry } from "@/features/auth/session-entry";
import { cancelWithdrawal } from "@/features/auth/member-withdrawal";
import WithdrawalPending from "./WithdrawalPending";
import { socialSignInUrl, WITHDRAWN_MESSAGE, type SocialProvider } from "@/features/auth/social-auth";
import { Button } from "../../app/ui/Button";
import AuthScreen from "./AuthScreen";
import AppSplash from "../onboarding/AppSplash";
import AuthProviderIcon from "./AuthProviderIcon";
import { movePage } from "../home/page-move";
import MemoryConsentGate from "../memory/MemoryConsentGate";
import MemberBasicsGate from "../onboarding/MemberBasicsGate";
import "../onboarding/first-run.css";

/** signOut(farewell): 환영 화면으로 돌아가며 farewell 한 줄을 보여 준다(탈퇴를 마쳤을 때). */
export type SignOut = (farewell?: string) => Promise<void>;

export default function AuthGate({ children }: { children: (userId: string, signOut: SignOut) => React.ReactNode }) {
  const client = browserLogin();
  const [userId, setUserId] = useState<string | null>(null);
  const [loading, setLoading] = useState(isApiConfigured);
  const [checkFailed, setCheckFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const [busy, setBusy] = useState(false);
  const busyRef = useRef(false);
  const [provider, setProvider] = useState<SocialProvider | null>(null);
  const [error, setError] = useState("");
  // 환영 화면에 남기는 한 줄(탈퇴를 마쳤거나 탈퇴한 계정으로 들어오려 할 때). 로그인 확인이 다시 돌아도 지우지 않고, 시작 버튼을 누르면 지운다.
  const [farewell, setFarewell] = useState("");
  // 탈퇴 유예기간(7일) 안에 다시 로그인한 회원: 앱에 들이지 않고 탈퇴를 취소할지 묻는다.
  const [pendingWithdrawal, setPendingWithdrawal] = useState<{ id: string; until: string } | null>(null);
  const [cancelError, setCancelError] = useState("");
  const checkGeneration = useRef(0);

  const enter = useCallback((entry: Entry) => {
    if (entry.kind === "withdrawn") {
      // 탈퇴한 계정의 남은 세션은 이 기기에서 지우고 환영 화면에 이유를 알린다.
      setFarewell(WITHDRAWN_MESSAGE);
      void client?.auth.signOut();
    }
    const memberId = entry.kind === "member" ? entry.id : null;
    setPendingWithdrawal(entry.kind === "withdrawal-pending" ? { id: entry.id, until: entry.until } : null);
    setCancelError("");
    setLoading(false);
    setCheckFailed(entry.kind === "retry");
    setLocalOwner(memberId);
    setUserId(memberId);
    if (entry.kind === "login" || entry.kind === "withdrawn") setError("");
  }, [client]);

  useEffect(() => {
    if (!client) return;
    let active = true;
    const generation = ++checkGeneration.current;
    void checkEntry(client).then(result => {
      if (!active || generation !== checkGeneration.current) return;
      // 확인을 마치고 홈(또는 시트)으로 들어갈 때는 시트 단계를 마칠 때와 같은 화면 넘김으로 바꾼다.
      if (attempt > 0 && result.kind === "member") void movePage("enter", () => enter(result)); else enter(result);
    });
    return () => { active = false; };
  }, [client, attempt, enter]);

  useEffect(() => {
    if (!client) return;
    const { data } = client.auth.onAuthStateChange(event => {
      if (event === "SIGNED_OUT") {
        checkGeneration.current++;
        // 로그아웃해서 환영 화면으로 돌아갈 때도 시트를 마칠 때와 같은 화면 넘김을 쓴다.
        void movePage("enter", () => enter({ kind: "login" })); return;
      }
      // 다른 탭에서 다른 계정으로 로그인했다. 이 탭도 그 계정으로 다시 확인한다.
      if (!userId && busyRef.current) return;
      checkGeneration.current++;
      if (userId) setLoading(true);
      setAttempt(n => n + 1);
    });
    const recover = () => { if (checkFailed && !busyRef.current) setAttempt(n => n + 1); };
    window.addEventListener("online", recover);
    window.addEventListener("focus", recover);
    return () => { data.subscription.unsubscribe(); window.removeEventListener("online", recover); window.removeEventListener("focus", recover); };
  }, [client, userId, checkFailed, enter]);

  const signOut = useCallback<SignOut>(async (message) => {
    // 버튼 onClick에 바로 넘겨도 이벤트를 문구로 보지 않는다.
    if (typeof message === "string" && message) setFarewell(message);
    const result = await client?.auth.signOut();
    // 성공하면 SIGNED_OUT 이벤트가 화면 넘김과 함께 환영 화면으로 바꾼다(여기서 또 바꾸면 넘김이 끊긴다). 실패하면 다시 확인 화면.
    if (!client || result?.error) enter({ kind: result?.error ? "retry" : "login" });
  }, [client, enter]);

  /** 유예기간 안의 탈퇴 취소: 성공하면 다시 확인해서 그대로 앱에 들어간다. 그사이 기간이 끝났으면 탈퇴한 계정으로 돌려보낸다. */
  async function undoWithdrawal() {
    if (!client || busyRef.current) return;
    setWorking(true); setCancelError("");
    try {
      const result = await cancelWithdrawal(client, AbortSignal.timeout(10000));
      if (result === "expired") { await signOut(WITHDRAWN_MESSAGE); return; }
      if (result === "not_member") { setCancelError("회원 정보를 찾지 못했어요. 로그아웃한 뒤 다시 시도해 주세요."); return; }
      checkGeneration.current++;
      setAttempt(n => n + 1);
    } catch { setCancelError("탈퇴를 취소하지 못했어요. 연결을 확인하고 다시 시도해 주세요."); }
    finally { setWorking(false); }
  }

  function setWorking(value: boolean) { busyRef.current = value; setBusy(value); }
  async function startSocial(provider: SocialProvider) {
    if (!client || busyRef.current) return;
    setProvider(provider); setWorking(true); setError(""); setFarewell("");
    try {
      const url = await socialSignInUrl(client, provider);
      location.assign(url);
    } catch (e) {
      setError(e instanceof Error && e.name === "Error" ? e.message : "로그인에 연결하지 못했어요. 잠시 후 다시 시도해 주세요.");
      setWorking(false); setProvider(null);
    }
  }

  return <AppSplash waiting={loading && attempt === 0}>{renderScreen()}</AppSplash>;

  function renderScreen() {
    const brand = <h1 className="here-auth-brand"><span>나와 가장 가까운 친구</span><span>here</span></h1>;
    if (loading) return <AuthScreen key={attempt} loading
      onRetry={() => { checkGeneration.current++; setAttempt(n => n + 1); }} onSignOut={() => { void signOut(); }} />;
    if (checkFailed) return <AuthScreen>
      <div className="here-auth-welcome">{brand}<div className="here-auth-welcomeBottom here-auth-retry">
        <p role="alert" className="here-auth-unavailable">연결하지 못했어요</p>
        <Button tone="ink" fullWidth onClick={() => { setLoading(true); setAttempt(n => n + 1); }}>다시 확인</Button>
        <Button variant="tonal" tone="ink" fullWidth onClick={() => { void signOut(); }}>로그아웃</Button>
      </div></div>
    </AuthScreen>;
    if (pendingWithdrawal) return <WithdrawalPending until={pendingWithdrawal.until} busy={busy} error={cancelError}
      onCancel={() => { void undoWithdrawal(); }} onSignOut={() => { void signOut(); }} />;
    // 로그인 뒤 시트 단계: 기억 동의 → 성별·생년월일(새 회원만) → 캐릭터 만나기·홈. 화면 넘김은 마지막 시트 단계가 맡는다.
    if (userId) return <MemoryConsentGate key={userId} userId={userId} signOut={signOut} handoff>
      <MemberBasicsGate userId={userId} signOut={signOut}>{children(userId, signOut)}</MemberBasicsGate>
    </MemoryConsentGate>;

    return <AuthScreen welcome>
      <div className="here-auth-welcome">{brand}
        <div className="here-auth-welcomeBottom">
          {error && <p role="alert" className="here-auth-unavailable auth-provider-error">{error}</p>}
          {!error && farewell && <p role="status" className="here-auth-unavailable auth-provider-error">{farewell}</p>}
          {client ? <div className="here-auth-actions">
            <Button className="auth-provider-button auth-provider-kakao" tone="ink" fullWidth loading={busy && provider === "kakao"} disabled={busy} onClick={() => { void startSocial("kakao"); }}><AuthProviderIcon provider="kakao" />카카오로 시작하기</Button>
            <Button className="auth-provider-button auth-provider-google" tone="ink" fullWidth loading={busy && provider === "google"} disabled={busy} onClick={() => { void startSocial("google"); }}><AuthProviderIcon provider="google" />구글로 시작하기</Button>
          </div> : <p role="status" className="here-auth-unavailable">로그인을 준비하고 있어요.<br />잠시 후 다시 방문해 주세요.</p>}
        </div>
      </div>
    </AuthScreen>;
  }
}
