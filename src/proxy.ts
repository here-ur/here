import { NextResponse, type NextRequest } from "next/server";
import { devCanonicalAddress } from "./lib/dev-canonical-address";

export function proxy(request: NextRequest) {
  const canonical = devCanonicalAddress(request.url, request.method, {
    VERCEL_ENV: process.env.VERCEL_ENV,
    VERCEL_GIT_COMMIT_REF: process.env.VERCEL_GIT_COMMIT_REF,
  });
  if (canonical) return NextResponse.redirect(canonical, { status: 307, headers: { "Cache-Control": "private, no-store" } });
  const response = NextResponse.next({ request });
  response.headers.set("Cache-Control", "private, no-store");
  return response;
}

export const config = { matcher: ["/"] };
