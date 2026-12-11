"use client";

import { useEffect, useLayoutEffect, useRef, useState } from "react";
import type { Msg } from "@/lib/log";
import { ChatMarkdown } from "@/features/chat/chat-markdown";
import { Icon } from "../../app/art";
import "./bubble-menu.css";

/** 꾹 누른 말풍선의 위치(홈 화면 기준 px). */
export type HeldRect = { top: number; left: number; right: number; width: number; height: number };

/** 고양이 말풍선에 남기는 반응(시안, 2026-11-30). 화면에만 보이고 저장·전송하지 않는다. */
export const REACTIONS = [
  { emoji: "❤️", label: "하트" },
  { emoji: "👍", label: "좋아요" },
  { emoji: "👎", label: "별로예요" },
  { emoji: "😂", label: "웃겨요" },
  { emoji: "‼️", label: "놀라워요" },
  { emoji: "❓", label: "궁금해요" },
] as const;

export function reactionLabel(emoji: string) {
  return REACTIONS.find(r => r.emoji === emoji)?.label ?? emoji;
}

async function copyText(text: string) {
  try {
    await navigator.clipboard.writeText(text);
    return true;
  } catch {
    // 클립보드 권한이 없는 브라우저: 숨긴 글자 칸을 골라 복사한다.
    const area = document.createElement("textarea");
    area.value = text;
    area.setAttribute("readonly", "");
    area.style.cssText = "position:fixed;opacity:0;pointer-events:none";
    document.body.appendChild(area);
    area.select();
    const ok = document.execCommand("copy");
    area.remove();
    return ok;
  }
}

/** 말풍선을 꾹 누르면(마우스는 오른쪽 클릭) 뜨는 메뉴. 레퍼런스(iOS 메시지) 기준:
 * 뒤는 흐려지고, 누른 말풍선이 제자리에서 떠오르며, 위에 반응 줄(고양이 말풍선만), 아래에 시각·복사 메뉴가 붙는다.
 * 바깥을 누르거나 Escape로 닫는다. */
export default function BubbleMenu({ message, rect, when, reaction, onReact, onClose }: {
  message: Msg;
  rect: HeldRect;
  /** 메뉴 맨 위에 적는 시각(예: "오늘 오후 10:59"). 시각이 없는 메시지는 비운다. */
  when: string;
  reaction?: string;
  onReact: (emoji: string) => void;
  onClose: () => void;
}) {
  const stackRef = useRef<HTMLDivElement>(null);
  const bubbleRef = useRef<HTMLDivElement>(null);
  const [top, setTop] = useState<number | null>(null);
  const [copied, setCopied] = useState(false);
  const assistant = message.role === "assistant";
  const onCloseRef = useRef(onClose);
  useEffect(() => { onCloseRef.current = onClose; }, [onClose]);

  // 말풍선이 원래 있던 높이에 오도록 위치를 잡고, 반응 줄·메뉴가 화면 밖으로 나가면 안쪽으로 당긴다.
  useLayoutEffect(() => {
    const stack = stackRef.current;
    const bubble = bubbleRef.current;
    const frame = stack?.offsetParent as HTMLElement | null;
    if (!stack || !bubble || !frame) return;
    const above = bubble.offsetTop; // 반응 줄 높이 + 간격
    const wanted = rect.top - above;
    const min = 16;
    const max = frame.clientHeight - stack.offsetHeight - 24;
    setTop(Math.round(Math.max(min, Math.min(wanted, max))));
  }, [rect.top]);

  useEffect(() => {
    const key = (event: KeyboardEvent) => { if (event.key === "Escape") { event.preventDefault(); onCloseRef.current(); } };
    document.addEventListener("keydown", key);
    const frame = requestAnimationFrame(() => // 손가락으로 연 메뉴에서는 초점 테두리를 그리지 않는다(키보드로 움직이면 그때 보인다).
      stackRef.current?.querySelector<HTMLElement>("button")?.focus({ preventScroll: true, focusVisible: false } as FocusOptions));
    return () => { document.removeEventListener("keydown", key); cancelAnimationFrame(frame); };
  }, []);

  async function copy() {
    const text = bubbleRef.current?.innerText.trim() || message.content;
    if (await copyText(text)) {
      setCopied(true);
      window.setTimeout(() => onCloseRef.current(), 650);
    }
  }

  const side = assistant ? { left: rect.left } : { right: rect.right };
  return (
    <div className="bubble-menu" role="dialog" aria-modal="true" aria-label="말풍선 메뉴">
      <div className="bubble-menu-scrim" onClick={onClose} aria-hidden="true" />
      <div ref={stackRef} className="bubble-menu-stack" data-role={message.role} style={{ ...side, top: top ?? rect.top, visibility: top === null ? "hidden" : undefined }}>
        {assistant && <div className="bubble-menu-reactions" role="group" aria-label="반응 남기기">
          {REACTIONS.map(r => <button key={r.emoji} type="button" aria-label={r.label} aria-pressed={reaction === r.emoji} onClick={() => onReact(r.emoji)}>
            <span aria-hidden="true">{r.emoji}</span>
          </button>)}
        </div>}
        <div className="home-message bubble-menu-bubble" data-role={message.role} aria-hidden="true">
          {assistant
            ? <div ref={bubbleRef} className="home-message-bubble" style={{ width: rect.width }}><ChatMarkdown content={message.content} /></div>
            : <p ref={bubbleRef as React.RefObject<HTMLParagraphElement | null>} style={{ width: rect.width }}>{message.content}</p>}
          {/* 반응은 말풍선 밖(감싼 상자)에 붙인다. 긴 답은 말풍선 안에서 스크롤하므로 안에 두면 모서리에서 잘린다. */}
          {assistant && reaction && <span className="home-reaction">{reaction}</span>}
        </div>
        <div className="bubble-menu-list">
          {when && <p className="bubble-menu-time">{when}</p>}
          <button type="button" onClick={() => void copy()}>
            <span>{copied ? "복사했어요" : "복사"}</span>
            <Icon name={copied ? "check" : "copy"} size={20} />
          </button>
        </div>
      </div>
    </div>
  );
}
