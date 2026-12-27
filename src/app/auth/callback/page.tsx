"use client";

import { useEffect, useState } from "react";
import { loginResultIn, WITHDRAWN_MESSAGE, type LoginResult } from "@/features/auth/social-auth";
import AuthScreen from "../../../features/auth/AuthScreen";
import { Button } from "../../ui/Button";

/** 카카오·구글 로그인을 마치지 못했을 때 서버가 보내는 화면. 성공하면 서버가 바로 홈으로 보낸다. */
export default function AuthCallback() {
  const [result, setResult] = useState<LoginResult | null>(null);
  useEffect(() => {
    const timer = setTimeout(() => {
      setResult(loginResultIn(location.search));
      history.replaceState(null, "", "/auth/callback");
    }, 0);
    return () => clearTimeout(timer);
  }, []);
  if (!result) return <AuthScreen loading />;
  return <AuthScreen>
    <div className="here-auth-welcome"><div className="here-auth-welcomeBottom here-auth-retry">
      <p role="alert" className="here-auth-unavailable">{result === "withdrawn" ? WITHDRAWN_MESSAGE : result === "cancelled" ? <>로그인을 취소했어요.<br />원할 때 다시 시작할 수 있어요.</> : <>로그인을 완료하지 못했어요.<br />시작한 브라우저에서 다시 시도해 주세요.</>}</p>
      <Button tone="ink" fullWidth onClick={() => location.replace("/")}>로그인 화면으로</Button>
    </div></div>
  </AuthScreen>;
}
