"use client";

import { useEffect, useRef, useState } from "react";
import { flushSync } from "react-dom";
import { markMicrophoneNoticeSeen, microphoneAskStep, microphoneErrorMessage, requestMicrophoneOnEntry, microphonePermission, requestMicrophonePermission } from "@/features/voice/microphone-permission";
import Sheet from "../home/Sheet";
import { Icon } from "../../app/art";
import { Button } from "../../app/ui/Button";
import "../onboarding/first-run.css";

const BLOCKED = "마이크가 차단돼 있어요. 브라우저의 사이트 설정에서 허용하거나, 글로 먼저 이야기할 수 있어요.";

/** 앱 진입 시 Chrome 권한이 미결정이면 한 번 요청한다. 통화는 시작하지 않는다. */
export function MicrophonePermissionOnEntry() {
  useEffect(() => {
    void requestMicrophoneOnEntry(navigator, window.isSecureContext).catch(() => {
      // Dismissal/OS blocking must not interrupt entry. The microphone button shows recovery help.
    });
  }, []);
  return null;
}

/** 진입 요청을 닫았거나 브라우저가 자동 요청을 지원하지 않을 때 쓰는 안내 시트. */
export function MicrophonePermissionSheet({ busy, error, onAllow, onText, onClose }: {
  busy: boolean; error: string; onAllow: () => void; onText: () => void; onClose: () => void;
}) {
  return <Sheet title="목소리로 이야기하려면 마이크가 필요해요" onClose={onClose} headerless slide locked={busy} className="mic-ask-sheet">
    <div className="mic-ask fr-scope">
      <span className="mic-ask-badge" aria-hidden="true"><Icon name="mic" size={30} /></span>
      <p className="mic-ask-title" aria-hidden="true">목소리로 이야기하려면<br />마이크가 필요해요</p>
      <p className="mic-ask-desc">허용하면 바로 음성 대화를 시작해요. 목소리는 답변을 만들기 위해 AI 서비스로 보내요.</p>
      {error && <p role="alert" className="fr-error">{error}</p>}
      {busy && <p role="status" className="fr-note">브라우저의 마이크 권한 창을 확인해 주세요.</p>}
      <Button tone="ink" fullWidth loading={busy} onClick={onAllow}>마이크 사용 허용</Button>
      <Button variant="plain" className="fr-link" disabled={busy} onClick={onText}>지금은 글로 이야기할게요</Button>
    </div>
  </Sheet>;
}

/** 마이크를 누를 때 실제 권한을 다시 확인하고, 허용된 경우에만 바로 음성을 시작한다. */
export function useMicrophoneAsk(start: () => void, toText: () => void, focusText?: () => void, focusVoice?: () => void) {
  const [sheet, setSheet] = useState<{ busy: boolean; error: string } | null>(null);
  const checking = useRef(false);

  async function ask() {
    if (checking.current) return;
    const context = { supported: window.isSecureContext && Boolean(navigator.mediaDevices?.getUserMedia) };
    if (!context.supported) {
      setSheet({ busy: false, error: window.isSecureContext ? "이 브라우저에서는 마이크를 사용할 수 없어요. Chrome에서 Here를 열어 주세요." : "마이크는 HTTPS 주소나 localhost에서 사용할 수 있어요. 보안 연결로 Here를 열어 주세요." });
      return;
    }
    checking.current = true;
    try {
      const step = microphoneAskStep({ ...context, permission: await microphonePermission(navigator) });
      if (step === "start") { markMicrophoneNoticeSeen(); start(); return; }
      setSheet({ busy: false, error: step === "blocked" ? BLOCKED : "" });
    } finally {
      checking.current = false;
    }
  }

  async function allow() {
    if (sheet?.busy) return;
    setSheet({ busy: true, error: "" });
    try {
      await requestMicrophonePermission(navigator.mediaDevices);
      markMicrophoneNoticeSeen();
      flushSync(() => { setSheet(null); start(); });
    } catch (error) {
      setSheet({ busy: false, error: microphoneErrorMessage(error) });
      return;
    }
    focusVoice?.();
  }

  const element = sheet && <MicrophonePermissionSheet busy={sheet.busy} error={sheet.error}
    onAllow={() => { void allow(); }}
    onText={() => { flushSync(() => { setSheet(null); toText(); }); focusText?.(); }}
    onClose={() => setSheet(null)} />;
  return { ask: () => { void ask(); }, sheet: element };
}
