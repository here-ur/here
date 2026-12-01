"use client";

import { Button } from "./ui/Button";
import List from "framework7-react/components/list.js";
import ListItem from "framework7-react/components/list-item.js";
import { useEffect, useRef, useState } from "react";
import Image from "next/image";
import "./drawer-menu.css";
import { type QuotaStatus, quotaSummary, quotaTotal, voiceLeft, voiceShort } from "@/lib/quota-status";
import { Icon } from "./art";
import { SWIPE_IGNORE_SELECTOR, SWIPE_SETTLE_MS, swipeCloses, swipeOffset, swipeStart } from "@/lib/drawer-swipe";


// Figma 455:209의 메뉴. 설정은 전체 화면 페이지(Settings.tsx)로 연다(2026-12-01).
/** 메뉴·설정의 한 줄: Framework7 iOS 목록의 링크 줄(ListItem link).
 * List는 바로 아래 자식이 ListItem일 때만 <ul>로 감싸므로, 이 줄을 쓰는 List 안에는 <ul>을 직접 둔다.
 * href="#"은 Framework7이 기본 이동을 막고 라우터로 넘기지 않아서, 누르면 onClick만 실행된다. */
function MenuItem({ icon, title, after, onClick, danger, chevron = true }: { icon?: React.ReactNode; title: string; after?: string; onClick: () => void; danger?: boolean; chevron?: boolean }) {
  return (
    <ListItem
      link="#"
      noChevron={!chevron}
      title={title}
      after={after}
      className={danger ? "here-menu-danger" : undefined}
      onClick={(event: React.MouseEvent) => { event.preventDefault(); onClick(); }}
    >
      {icon && <span slot="media" className="here-menu-icon grid size-5 place-items-center text-cat-ink">{icon}</span>}
    </ListItem>
  );
}

/** 서버의 실제 남은 대화량. 글과 음성을 합쳐 막대 하나와 퍼센트로 보여 준다(2026-11-30, 사용자 결정).
 * 화면에는 퍼센트만 두고, 글 횟수·음성 시간은 화면 읽기 프로그램에만 읽어 준다. */
function QuotaLine({ status }: { status: QuotaStatus }) {
  const { percent, state } = quotaTotal(status);
  const detail = `글 ${quotaSummary(status).chatLeft}번${status.voice ? `, 음성 ${voiceShort(voiceLeft(status.voice).seconds)}` : ""}`;
  return (
    <div role="group" aria-label={`오늘 남은 대화 ${percent}%. ${detail} 남았어요.${state === "out" ? " 한국 시간 자정에 다시 채워져요." : ""}`} className="here-menu-quota" data-state={state}>
      <span aria-hidden="true" className="here-menu-quota-track">
        <span className="here-menu-quota-fill" style={{ width: `${percent}%` }} />
      </span>
      <p aria-hidden="true" className="here-menu-quota-label"><b>{percent}%</b><span>오늘 남은 대화</span></p>
    </div>
  );
}

/** 리포트(라이브러리) 아이콘. 리포트가 하늘 달력을 담아서 홈 헤더와 메뉴에서 같은 달력 모양을 쓴다. */
export function CalendarIcon({ size = 20 }: { size?: number }) {
  return <Icon name="calendar" size={size} />;
}

function MenuIcon({ name }: { name: "library" | "friends" | "help" | "character" | "settings" }) {
  return <Image src={`/menu/${name}.svg`} alt="" width={24} height={24} />;
}

export default function Drawer({
  open,
  onClose,
  onLibrary,
  onCustomize,
  onHelp,
  onFriends,
  onSettings,
  covered = false,
  loadQuota,
}: {
  open: boolean;
  onClose: () => void;
  onLibrary: () => void;
  onCustomize: () => void;
  onHelp: () => void;
  onFriends: () => void;
  /** 설정(전체 화면)을 연다. 내 이름·효과음·로그아웃·회원탈퇴는 그 페이지에 있다. */
  onSettings: () => void;
  /** 설정이 메뉴 위를 덮고 있는 동안 true. 메뉴는 밑에 열린 채로 두되 키보드·포커스는 설정에 넘긴다. */
  covered?: boolean;
  loadQuota?: (signal: AbortSignal) => Promise<QuotaStatus | null>;
}) {
  const panelRef = useRef<HTMLElement>(null);
  const [quota, setQuota] = useState<QuotaStatus | null>(null);
  const onCloseRef = useRef(onClose);
  useEffect(() => { onCloseRef.current = onClose; }, [onClose]);

  // 왼쪽으로 밀어 닫기: 옆으로 10px 넘게 밀면 패널이 손가락을 따라오고, 30% 넘게 밀거나 빠르게 튕기면 닫힌다.
  // 세로로 움직이면 목록 스크롤로 두고, 밀고 난 뒤의 클릭은 메뉴 항목에 전달하지 않는다. 판단 기준은 src/lib/drawer-swipe.ts에 있다.
  const drag = useRef<{ id: number; x: number; y: number; dx: number; at: number; active: boolean } | null>(null);
  const swiped = useRef(false);
  // 밀어 닫은 뒤 패널을 원래 스타일로 되돌리는 타이머. 그 사이에 다시 열면 지운다.
  const settle = useRef<number | undefined>(undefined);
  const swipe = {
    onPointerDown: (event: React.PointerEvent<HTMLElement>) => {
      if (!open || event.button !== 0) return;
      // 입력칸에서 글자를 고르느라 옆으로 끄는 건 밀어 닫기로 보지 않는다.
      if (event.target instanceof Element && event.target.closest(SWIPE_IGNORE_SELECTOR)) return;
      drag.current = { id: event.pointerId, x: event.clientX, y: event.clientY, dx: 0, at: performance.now(), active: false };
      swiped.current = false;
    },
    onPointerMove: (event: React.PointerEvent<HTMLElement>) => {
      const d = drag.current;
      const panel = panelRef.current;
      if (!d || d.id !== event.pointerId || !panel) return;
      const dx = event.clientX - d.x;
      const dy = event.clientY - d.y;
      if (!d.active) {
        const start = swipeStart(dx, dy);
        if (start === "scroll") { drag.current = null; return; }
        if (start === "wait") return;
        d.active = true;
        swiped.current = true;
        try { panel.setPointerCapture(event.pointerId); } catch { /* 이미 끝난 포인터면 붙잡지 않고 계속 따라간다 */ }
        panel.style.transition = "none";
      }
      d.dx = swipeOffset(dx);
      panel.style.translate = `${d.dx}px 0`;
    },
    onPointerUp: (event: React.PointerEvent<HTMLElement>) => {
      const d = drag.current;
      const panel = panelRef.current;
      drag.current = null;
      if (!d?.active || !panel) return;
      // 밀기 바로 뒤의 클릭 한 번만 막고, 그 뒤 키보드·보조기기 동작은 그대로 통과시킨다.
      window.setTimeout(() => { swiped.current = false; }, 0);
      const close = swipeCloses(d.dx, performance.now() - d.at, panel.offsetWidth, event.type !== "pointerup");
      panel.style.transition = "";
      // 닫을 때는 지금 자리에서 끝까지 미끄러져 나가고, 아니면 제자리로 돌아온다.
      panel.style.translate = close ? "-100% 0" : "";
      window.clearTimeout(settle.current);
      if (close) {
        onClose();
        settle.current = window.setTimeout(() => { panel.style.translate = ""; }, SWIPE_SETTLE_MS);
      }
    },
    onClickCapture: (event: React.MouseEvent<HTMLElement>) => {
      if (!swiped.current) return;
      swiped.current = false;
      event.preventDefault();
      event.stopPropagation();
    },
  };
  // 밀어 닫은 직후 다시 열면 남아 있는 '-100%' 위치가 열림 스타일(translate-x-0)을 덮어 패널이 화면 밖에 남는다.
  // 열릴 때 타이머를 지우고 위치를 바로 되돌려, 보통 열 때처럼 미끄러져 들어오게 한다.
  useEffect(() => {
    if (!open) return;
    window.clearTimeout(settle.current);
    if (panelRef.current) panelRef.current.style.translate = "";
  }, [open]);
  useEffect(() => () => window.clearTimeout(settle.current), []);
  const loadQuotaRef = useRef(loadQuota);
  useEffect(() => { loadQuotaRef.current = loadQuota; }, [loadQuota]);
  // 메뉴를 연 버튼(홈의 메뉴 버튼)을 기억해 두었다가 메뉴가 닫히면 그리로 포커스를 돌려준다.
  // 메뉴 위에 페이지(리포트·캐릭터 꾸미기·설정)가 열렸다 닫히는 동안에는 건드리지 않는다.
  const lastRow = useRef<HTMLElement | null>(null); // 페이지를 연 메뉴 줄. 페이지에서 돌아오면 그 줄로 포커스를 돌려준다.
  useEffect(() => {
    if (!open) return;
    const previous = document.activeElement as HTMLElement | null;
    const panel = panelRef.current;
    const remember = (event: MouseEvent) => { lastRow.current = (event.target as Element | null)?.closest<HTMLElement>("button, a[href]") ?? null; };
    panel?.addEventListener("click", remember, true);
    return () => {
      panel?.removeEventListener("click", remember, true);
      lastRow.current = null;
      if (previous?.isConnected) previous.focus({ preventScroll: true });
    };
  }, [open]);
  useEffect(() => {
    if (!open || covered) return;
    const panel = panelRef.current;
    const controls = () => Array.from(panel?.querySelectorAll<HTMLElement>('button:not(:disabled), a[href], [tabindex="0"]') ?? []);
    const trap = (event: KeyboardEvent) => {
      if (event.key === "Escape") { event.preventDefault(); onCloseRef.current(); }
      if (event.key !== "Tab") return;
      const items = controls();
      const first = items[0];
      const last = items.at(-1);
      if (event.shiftKey && (document.activeElement === first || !panel?.contains(document.activeElement))) {
        event.preventDefault(); last?.focus();
      } else if (!event.shiftKey && (document.activeElement === last || !panel?.contains(document.activeElement))) {
        event.preventDefault(); first?.focus();
      }
    };
    document.addEventListener("keydown", trap);
    return () => document.removeEventListener("keydown", trap);
  }, [open, covered]);
  useEffect(() => {
    // 열 때마다 서버에서 오늘 남은 대화량을 새로 읽는다. 실패하면 줄을 감춘다.
    const load = loadQuotaRef.current;
    if (!open || !load) return;
    const controller = new AbortController();
    load(controller.signal).then((next) => { if (!controller.signal.aborted) setQuota(next); }, () => {});
    return () => controller.abort();
  }, [open]);
  useEffect(() => {
    // 열림 스타일과 inert가 반영된 다음 메뉴의 첫 항목으로 포커스를 옮긴다. 페이지에서 돌아왔을 때는 그 페이지를 연 줄로.
    if (!open || covered) return;
    const frame = requestAnimationFrame(() => {
      const row = lastRow.current?.isConnected ? lastRow.current : panelRef.current?.querySelector<HTMLElement>("button:not(:disabled), a[href]");
      row?.focus({ preventScroll: true });
    });
    return () => cancelAnimationFrame(frame);
  }, [open, covered]);
  return (
    <div className="here-menu-overlay absolute inset-0 z-40" data-open={open} aria-hidden={!open || covered} inert={!open || covered}>
      {/* 메뉴 뒤에는 지금 홈이 그대로 비친다(예전에는 옛 홈 그림을 따로 깔아서 홈 배경이 바뀐 뒤 옛 화면이 보였다). */}
      <div className="here-menu-scrim" aria-hidden="true" />
      <div onClick={onClose} className="here-menu-dismiss absolute inset-0" aria-hidden="true" />
      <nav
        ref={panelRef}
        aria-label="메뉴"
        role="dialog"
        aria-modal="true"
        inert={!open}
        data-view="menu"
        {...swipe}
        onPointerCancel={swipe.onPointerUp}
        className={`here-panel here-drawer here-list-compact absolute inset-y-0 left-0 flex w-[82%] max-w-[340px] flex-col overflow-y-auto rounded-r-r6 px-gutter pt-6 pb-5 transition-transform duration-300 ease-enter ${
          open ? "translate-x-0 shadow-[10px_0_40px_rgba(35,32,27,.12)]" : "-translate-x-full"
        }`}
      >
        <div className="here-drawer-view" data-view="menu">
          <div className="here-menu-primary">
            <List className="here-design-menu-list">
              <ul>
                <MenuItem onClick={onLibrary} title="리포트" icon={<MenuIcon name="library" />} chevron={false} />
                <MenuItem onClick={onFriends} title="친구" icon={<MenuIcon name="friends" />} chevron={false} />
                <MenuItem onClick={onHelp} title="도움받기" icon={<MenuIcon name="help" />} chevron={false} />
              </ul>
            </List>
            <div className="here-menu-divider" aria-hidden="true"><span /></div>
            <List className="here-design-menu-list">
              <ul>
                <MenuItem onClick={onCustomize} title="캐릭터 꾸미기" icon={<MenuIcon name="character" />} chevron={false} />
              </ul>
            </List>
          </div>

          <div className="here-menu-footer">
            <List className="here-design-menu-list">
              <ul>
                <MenuItem onClick={onSettings} title="설정" icon={<MenuIcon name="settings" />} chevron={false} />
              </ul>
            </List>
            {quota ? <QuotaLine status={quota} /> : <div className="here-menu-quota" aria-hidden="true" />}
          </div>
        </div>
        {/* 화면에는 닫기 버튼을 두지 않는다(바깥 누르기·왼쪽으로 밀기·Escape로 닫는다). 키보드로 포커스하면 나타난다. */}
        <Button variant="plain" onClick={onClose} aria-label="메뉴 닫기" className="here-drawer-close"><Icon name="close" size={18} /></Button>
      </nav>
    </div>
  );
}
