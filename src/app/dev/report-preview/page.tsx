import { Suspense } from "react";
import { notFound } from "next/navigation";
import Preview from "./Preview";

type Query = Promise<{ [key: string]: string | string[] | undefined }>;

// ?data=quiet(이번 주에 이야기 없음) · ?data=empty(이야기한 날 없음)로 빈 상태를 볼 수 있다.
// 편지는 실제 앱처럼 준비 중(예시)이고, ?letter=on이면 기능을 열었을 때의 흐름(동의 → 쓰는 중 → 편지)을 흉내 낸다.
async function Sample({ searchParams }: { searchParams: Query }) {
  const { data, letter } = await searchParams;
  return <Preview sample={data === "quiet" || data === "empty" ? data : "full"} liveLetter={letter === "on"} />;
}

export default function Page({ searchParams }: { searchParams: Query }) {
  if (process.env.NODE_ENV !== "development") notFound();
  return <Suspense><Sample searchParams={searchParams} /></Suspense>;
}
