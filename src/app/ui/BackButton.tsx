import type { ComponentPropsWithRef } from "react";
import Image from "next/image";
import { Button } from "./Button";

/** 전체 화면 페이지(캐릭터 꾸미기 · 설정 · 리포트)의 뒤로 버튼. 세 화면에서 아이콘·크기·모양이 똑같아야 해서 한 곳에서 그린다.
 * 모양은 Figma 리포트 화면(4QCKjnxE16RnoJeZ8knsXH, 996:384) 그대로다(2026-12-02 사용자 요청): 바탕 없는 24px 화살표이고,
 * 그림은 Figma 원본(public/icons/back-chevron.svg)을 쓴다. 누르는 자리는 44px로 넓히고, 화면 헤더가 화살표가 왼쪽 24px에 오게 둔다.
 * 제목은 화살표에서 12px 띄워 왼쪽 정렬로 붙인다(.here-page-title). */
export function BackButton({ label, className, ...props }: { label: string } & Omit<ComponentPropsWithRef<"button">, "children" | "aria-label">) {
  return (
    <Button {...props} variant="plain" aria-label={label} className={["here-back ui-press", className].filter(Boolean).join(" ")}>
      <Image src="/icons/back-chevron.svg" alt="" width={24} height={24} unoptimized />
    </Button>
  );
}
