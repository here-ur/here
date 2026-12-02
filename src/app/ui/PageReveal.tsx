"use client";

import { useEffect, useRef, useState, type ReactNode } from "react";

/** 전체 화면 페이지(설정 · 캐릭터 꾸미기 · 리포트)가 열리고 닫히는 방식은 하나다(2026-12-01 사용자 요청: 세 페이지의 전환이 모두 같아야 함).
 * 열려 있는 메뉴(왼쪽 패널) 모양에서 시작해 화면 가득 넓어지고, 뒤로 가면 다시 메뉴 모양으로 줄어들며 사라진다(밑에 있던 화면이 드러난다).
 * 모양은 ui/foundation.css의 .here-page-reveal[data-phase]. 닫힐 때는 움직임이 끝난 뒤 onClosed를 부른다(동작 줄이기면 바로). */
export function usePageReveal(onClosed: () => void) {
  const [phase, setPhase] = useState<"enter" | "in" | "leave">("enter");
  useEffect(() => {
    let second = 0;
    const first = requestAnimationFrame(() => { second = requestAnimationFrame(() => setPhase("in")); });
    return () => { cancelAnimationFrame(first); cancelAnimationFrame(second); };
  }, []);
  const leaving = useRef(false);
  const close = () => {
    if (leaving.current) return;
    leaving.current = true;
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) { onClosed(); return; }
    setPhase("leave");
    window.setTimeout(onClosed, 340);
  };
  return { phase, close };
}

/** 스스로 전환을 갖지 않는 화면(리포트)을 감싸 같은 전환을 입힌다. children은 닫기 함수를 받아 뒤로 버튼에 연결한다.
 * Escape는 지금 보이는 뒤로 버튼을 누른 것과 같고(안쪽 화면이면 한 단계 뒤로), Tab은 이 페이지 안에서만 돈다.
 * covered: 이 위에 다른 페이지가 열려 있다. 그동안 키보드·포커스는 위 페이지가 갖는다. */
export function PageReveal({ label, onClosed, covered = false, className, children }: {
  label: string;
  onClosed: () => void;
  covered?: boolean;
  className?: string;
  children: (close: () => void) => ReactNode;
}) {
  const ref = useRef<HTMLDivElement>(null);
  const { phase, close } = usePageReveal(onClosed);

  useEffect(() => { ref.current?.querySelector<HTMLElement>(".here-back")?.focus({ preventScroll: true }); }, []);

  useEffect(() => {
    if (covered) return;
    const onKey = (event: KeyboardEvent) => {
      const root = ref.current;
      // 팝업(네이티브 dialog)이 떠 있으면 그쪽이 맡는다.
      if (event.defaultPrevented || !root || document.querySelector("dialog[open]")) return;
      if (event.key === "Escape") { event.preventDefault(); root.querySelector<HTMLElement>(".here-back:not(:disabled)")?.click(); return; }
      if (event.key !== "Tab") return;
      const items = Array.from(root.querySelectorAll<HTMLElement>('button:not(:disabled), a[href], input:not(:disabled), textarea:not(:disabled), [tabindex="0"]')).filter((el) => el.offsetParent !== null);
      const first = items[0], last = items.at(-1);
      if (event.shiftKey && (document.activeElement === first || !root.contains(document.activeElement))) { event.preventDefault(); last?.focus(); }
      else if (!event.shiftKey && (document.activeElement === last || !root.contains(document.activeElement))) { event.preventDefault(); first?.focus(); }
    };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [covered]);

  return (
    <div ref={ref} role="dialog" aria-modal="true" aria-label={label} className={["here-page-reveal here-page-reveal-frame", className].filter(Boolean).join(" ")} data-phase={phase} inert={covered}>
      {children(close)}
    </div>
  );
}
