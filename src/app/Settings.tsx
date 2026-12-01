"use client";

import { useEffect, useRef, useState, useSyncExternalStore } from "react";
import Image from "next/image";
import { Checkbox, Switch } from "./ui/Controls";
import { Button } from "./ui/Button";
import { TextField } from "./ui/TextField";
import { BackButton } from "./ui/BackButton";
import { Dialog } from "./ui/Dialog";
import { type Profile, cleanName, cleanNickname, josa } from "@/lib/onboarding";
import { WITHDRAWAL_GRACE_DAYS } from "@/lib/member-withdrawal";
import { getSfxEnabled, setSfxEnabled, subscribeSfx } from "@/lib/sfx";
import Buddy from "./Buddy";
import { Icon, type IconName } from "./art";
import "./settings-page.css";

type View = "settings" | "withdraw";

/** 화면 위쪽: 뒤로 화살표와 그 옆 왼쪽 정렬 제목(모양은 공통 BackButton · .here-page-title). */
function PageHeader({ title, backLabel, onBack, disabled, backRef }: { title: string; backLabel: string; onBack: () => void; disabled?: boolean; backRef?: React.Ref<HTMLButtonElement> }) {
  return (
    <header className="settings-header">
      <BackButton ref={backRef} label={backLabel} onClick={onBack} disabled={disabled} className="settings-back" />
      <h2 className="here-page-title">{title}</h2>
    </header>
  );
}

/** 카드 안 한 줄: 왼쪽 아이콘과 이름, 오른쪽에 값·동그란 화살표. 누를 수 없는 줄(앱 버전)은 onClick 없이 쓴다. */
function Row({ icon, title, value, tag, onClick }: { icon: IconName; title: string; value?: string; /** 이름 옆 작은 꼬리표(예: 개발용) */ tag?: string; onClick?: () => void }) {
  const body = <>
    <Icon name={icon} size={20} className="settings-row-icon" />
    <span className="settings-row-title">{title}{tag && <i className="settings-row-tag">{tag}</i>}</span>
    {value && <span className="settings-row-value">{value}</span>}
    {onClick && <span className="settings-row-go" aria-hidden="true"><Icon name="forward" size={14} /></span>}
  </>;
  return onClick
    ? <li><Button variant="plain" onClick={onClick} className="settings-row">{body}</Button></li>
    : <li><div className="settings-row">{body}</div></li>;
}

/** 효과음 켬/끔. 이 기기에만 저장한다. 음성 대화 중에는 설정과 상관없이 쉰다. */
function SfxRow() {
  const on = useSyncExternalStore(subscribeSfx, getSfxEnabled, () => true);
  return (
    <li>
      <Switch checked={on} onCheckedChange={setSfxEnabled} data-sfx="none" className="settings-row">
        <Icon name="soundOn" size={20} className="settings-row-icon" />
        <span className="settings-row-title">효과음</span>
      </Switch>
    </li>
  );
}

/** 설정 → 내 이름 / 고양이 이름. 설정 위에 뜨는 작은 팝업이다(2026-12-01 사용자 요청: 옆으로 넘어가는 화면 대신 팝업). 한 팝업을 두 이름에 같이 쓴다.
 * 내 이름은 캐릭터 만나기의 이름 단계와 같은 기준(cleanNickname, 12자), 고양이 이름은 캐릭터 꾸미기와 같은 기준(cleanName, 한글·영문·숫자 10자)이다.
 * 열리면 입력칸에 포커스를 두고 지금 이름을 모두 고른다. 저장하는 동안에는 닫히지 않는다. onSave는 성공하면 true(팝업을 닫는다), 실패하면 false. */
function NameDialog({ title, help, invalid, maxLength, current, clean, onClose, onSave }: {
  title: string; help: string; /** 다듬고 나면 남는 글자가 없을 때의 안내 */ invalid: string; maxLength: number;
  current: string; clean: (value: string) => string; onClose: () => void; onSave: (name: string) => Promise<boolean>;
}) {
  const [value, setValue] = useState(current);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const cleaned = clean(value);
  async function submit(event: React.FormEvent) {
    event.preventDefault();
    if (busy) return;
    if (!cleaned) { setError(invalid); return; }
    if (cleaned === current) { onClose(); return; }
    setBusy(true); setError("");
    const ok = await onSave(cleaned).catch(() => false);
    if (ok) { onClose(); return; }
    setBusy(false); setError("이름을 저장하지 못했어요. 연결을 확인하고 다시 시도해 주세요.");
  }
  return (
    <Dialog label={title} onClose={() => { if (!busy) onClose(); }} className="settings-name-dialog">
      <form noValidate onSubmit={submit}>
        <h2 className="settings-name-dialog-title">{title}</h2>
        <TextField label={title} hideLabel value={value} maxLength={maxLength} autoComplete="off" enterKeyHint="done" readOnly={busy} data-dialog-initial-focus
          onFocus={(e) => e.currentTarget.select()} onChange={(e) => { setValue(e.target.value); setError(""); }} error={error || undefined}
          help={error ? undefined : help} aria-invalid={error ? true : undefined} />
        <div className="settings-name-dialog-actions">
          <Button variant="tonal" tone="neutral" size="medium" disabled={busy} onClick={onClose}>취소</Button>
          <Button type="submit" tone="ink" size="medium" loading={busy} disabled={!value.trim()}>저장</Button>
        </div>
      </form>
    </Dialog>
  );
}

/** 설정 → 회원탈퇴. 무엇이 언제 지워지는지 보여 주고, 확인 칸을 고른 뒤에만 탈퇴할 수 있다.
 * onWithdraw는 성공하면 true(곧 로그아웃되어 환영 화면으로 간다), 실패하면 false. */
function WithdrawView({ name, onBack, onWithdraw }: { name: string; onBack: () => void; onWithdraw: () => Promise<boolean> }) {
  const [checked, setChecked] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function submit() {
    if (!checked || busy) return;
    setBusy(true); setError("");
    const ok = await onWithdraw().catch(() => false);
    // 성공하면 로그아웃이 이 화면을 닫으므로 버튼을 그대로 진행 중으로 둔다.
    if (!ok) { setBusy(false); setError("탈퇴를 완료하지 못했어요. 연결을 확인하고 다시 시도해 주세요."); }
  }
  return <>
    <PageHeader title="회원탈퇴" backLabel="설정으로 돌아가기" onBack={onBack} disabled={busy} />
    <div className="settings-form">
      <p className="settings-lead">탈퇴하기 전에 확인해 주세요</p>
      <ul className="settings-notes">
        <li>탈퇴하면 모든 기기에서 바로 로그아웃돼요.</li>
        <li>{WITHDRAWAL_GRACE_DAYS}일 안에 다시 로그인하면 탈퇴를 취소할 수 있어요.</li>
        <li>{WITHDRAWAL_GRACE_DAYS}일이 지나면 탈퇴가 확정되고, 그 뒤 1년 동안은 같은 카카오·구글·이메일 계정으로 다시 로그인하거나 가입할 수 없어요.</li>
        <li>서버에 있는 기억·대화 기록 같은 계정 정보는 탈퇴가 확정된 뒤 1년 동안 보관하고 모두 파기해요. 보관하는 동안 {josa(name, "과", "와")}의 대화에 쓰지 않아요.</li>
        <li>이 기기에 있는 대화 기록과 리포트는 바로 지워요. 탈퇴를 취소해도 돌아오지 않아요.</li>
      </ul>
      <Checkbox label="위 내용을 확인했어요" checked={checked} disabled={busy} onChange={(e) => setChecked(e.target.checked)} className="settings-check" />
      {error && <p role="alert" className="settings-error">{error}</p>}
      <Button tone="ink" fullWidth disabled={!checked} loading={busy} onClick={() => { void submit(); }} className="settings-submit">탈퇴하기</Button>
    </div>
  </>;
}

/** 설정(전체 화면, 2026-12-01 사용자 결정: 드로어 안에서 풀페이지로). 메뉴에서 누르면 열려 있는 메뉴가 화면 가득 넓어지며 설정이 되고,
 * 뒤로 가면 다시 메뉴 모양으로 줄어들어 메뉴로 돌아간다(메뉴는 설정 밑에 열린 채로 있다). 옆에서 밀려 들어오는 방식은 메뉴와 방향이 어긋나 어색했다.
 * 위에 고양이와 내 이름을 크게 두고, 아래 흰 판에 캐릭터 꾸미기 배너와 카드 묶음(내 이름 · 앱 · 로그아웃)을 둔다.
 * 회원탈퇴는 같은 페이지 안에서 옆으로 넘어가고, 내 이름·고양이 이름은 팝업으로 바꾼다. Escape는 한 단계 뒤로. */
export default function Settings({ profile, onClose, onCustomize, onSignOut, onReset, onSaveNickname, onSaveCompanion, onWithdraw }: {
  profile: Profile;
  onClose: () => void;
  /** 캐릭터 꾸미기로 간다(설정은 닫힌다). */
  onCustomize: () => void;
  onSignOut: () => void;
  /** 개발·테스트용 온보딩 다시 보기. 운영에서는 넘기지 않아 줄이 보이지 않는다. */
  onReset?: () => void;
  onSaveNickname: (nickname: string) => Promise<boolean>;
  /** 고양이 이름을 바꾼다(캐릭터 꾸미기에서도 바꿀 수 있다). */
  onSaveCompanion: (companion: string) => Promise<boolean>;
  onWithdraw: () => Promise<boolean>;
}) {
  const pageRef = useRef<HTMLElement>(null);
  const backRef = useRef<HTMLButtonElement>(null);
  const [phase, setPhase] = useState<"enter" | "in" | "leave">("enter");
  const [view, setViewState] = useState<View>("settings");
  const [dir, setDir] = useState<"forward" | "back" | null>(null);
  const setView = (next: View) => { setDir(next === "settings" ? "back" : "forward"); setViewState(next); };
  /** 열려 있는 이름 팝업. 떠 있는 동안 Escape·Tab은 팝업(네이티브 dialog)이 맡는다. */
  const [editing, setEditing] = useState<"name" | "companion" | null>(null);
  /** 팝업을 연 줄. 팝업이 닫히면 그 줄로 포커스를 돌려준다(React가 dialog를 먼저 떼어 내 브라우저가 돌려주지 못한다). */
  const opener = useRef<HTMLElement | null>(null);
  const openName = (which: "name" | "companion") => { opener.current = document.activeElement as HTMLElement | null; setEditing(which); };
  const closeName = () => {
    setEditing(null);
    requestAnimationFrame(() => { if (opener.current?.isConnected) opener.current.focus({ preventScroll: true }); opener.current = null; });
  };
  const name = profile.companion;

  // 들어올 때: 다음 프레임에 메뉴 모양에서 화면 가득 넓어지고, 뒤로 버튼에 포커스를 둔다.
  useEffect(() => {
    let second = 0;
    const first = requestAnimationFrame(() => { second = requestAnimationFrame(() => setPhase("in")); });
    backRef.current?.focus({ preventScroll: true });
    return () => { cancelAnimationFrame(first); cancelAnimationFrame(second); };
  }, []);
  // 안쪽 화면으로 넘어가거나 돌아오면 그 화면의 첫 버튼(뒤로)에 포커스를 둔다.
  useEffect(() => {
    if (!dir) return;
    const frame = requestAnimationFrame(() => pageRef.current?.querySelector<HTMLElement>("button:not(:disabled)")?.focus({ preventScroll: true }));
    return () => cancelAnimationFrame(frame);
  }, [view, dir]);

  const leaving = useRef(false);
  const close = () => {
    if (leaving.current) return;
    leaving.current = true;
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) { onClose(); return; }
    setPhase("leave");
    window.setTimeout(onClose, 340);
  };
  const back = () => { if (view === "settings") close(); else setView("settings"); };

  // Escape는 한 단계 뒤로, Tab은 페이지 안에서만 돈다(홈은 뒤에 그대로 있다).
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.defaultPrevented || editing) return;
      if (event.key === "Escape") { event.preventDefault(); back(); return; }
      if (event.key !== "Tab") return;
      const items = Array.from(pageRef.current?.querySelectorAll<HTMLElement>('button:not(:disabled), a[href], input:not(:disabled), [tabindex="0"]') ?? []).filter((el) => el.offsetParent !== null);
      const first = items[0], last = items.at(-1);
      if (event.shiftKey && (document.activeElement === first || !pageRef.current?.contains(document.activeElement))) { event.preventDefault(); last?.focus(); }
      else if (!event.shiftKey && (document.activeElement === last || !pageRef.current?.contains(document.activeElement))) { event.preventDefault(); first?.focus(); }
    };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  });

  return (
    <section ref={pageRef} role="dialog" aria-modal="true" aria-label={view === "withdraw" ? "회원탈퇴" : "설정"} className="settings-page" data-phase={phase}>
      <div key={view} className="settings-view" data-view={view} data-dir={dir ?? undefined}>
        {view === "withdraw" ? <WithdrawView name={name} onBack={() => setView("settings")} onWithdraw={onWithdraw} />
        : <>
          <PageHeader title="설정" backLabel="메뉴로 돌아가기" onBack={close} backRef={backRef} />
          <div className="settings-profile">
            <span className="settings-avatar" aria-hidden="true">
              <Buddy shape={profile.shape} color={profile.color} accessory={profile.accessory} size={114} state="idle" />
            </span>
            <p className="settings-name">{profile.nickname || "이름을 정해 주세요"}</p>
            <p className="settings-with">{josa(name, "과", "와")} 함께</p>
          </div>
          <div className="settings-sheet">
            {/* 레퍼런스의 초대 배너 자리: 고양이가 오른쪽에서 빼꼼 내다보는 캐릭터 꾸미기 배너. */}
            <Button variant="plain" onClick={onCustomize} className="settings-banner">
              <Icon name="paintbrush" size={20} className="settings-row-icon" />
              <span className="settings-row-title">캐릭터 꾸미기</span>
              <Image src="/characters/name-peek-left-v4.png" alt="" width={120} height={120} className="settings-banner-cat" />
            </Button>
            <ul className="settings-card">
              <Row icon="user" title="내 이름" value={profile.nickname || "정하지 않음"} onClick={() => openName("name")} />
              <Row icon="paw" title="고양이 이름" value={name} onClick={() => openName("companion")} />
            </ul>
            <ul className="settings-card">
              <SfxRow />
              <Row icon="info" title="앱 버전" value="0.1.0" />
            </ul>
            <ul className="settings-card">
              <Row icon="logout" title="로그아웃" onClick={onSignOut} />
              {onReset && <Row icon="refresh" title={`${name} 처음부터 다시 만들기`} tag="개발용" onClick={onReset} />}
            </ul>
            {/* 회원탈퇴는 눈에 띄지 않게 로그아웃 묶음 아래 작은 회색 글자로만 둔다(2026-11-25·11-30, 사용자 결정). */}
            <Button variant="plain" onClick={() => setView("withdraw")} className="settings-withdraw">회원탈퇴</Button>
          </div>
        </>}
      </div>
      {editing === "name" && <NameDialog title="내 이름" help={`${josa(name, "이", "가")} 이 이름으로 불러요.`} invalid="글자나 숫자로 적어 주세요." maxLength={12}
        current={profile.nickname} clean={cleanNickname} onClose={closeName} onSave={onSaveNickname} />}
      {editing === "companion" && <NameDialog title="고양이 이름" help="한글·영문·숫자로 10자까지 적을 수 있어요." invalid="한글·영문·숫자로 적어 주세요." maxLength={10}
        current={name} clean={(value) => cleanName(value, "")} onClose={closeName} onSave={onSaveCompanion} />}
    </section>
  );
}
