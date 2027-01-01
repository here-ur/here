type Deployment = { VERCEL_ENV?: string; VERCEL_GIT_COMMIT_REF?: string };

export function devCanonicalAddress(input: string, method: string, env: Deployment): string | null {
  if (env.VERCEL_ENV !== "preview" || env.VERCEL_GIT_COMMIT_REF !== "dev") return null;
  if (method !== "GET" && method !== "HEAD") return null;
  const url = new URL(input);
  const isVercelAddress = url.hostname === "here-dev.vercel.app" || /^here-[a-z0-9-]+-here23\.vercel\.app$/.test(url.hostname);
  if (url.pathname !== "/" || !isVercelAddress) return null;
  // 로그인과 API는 이 주소에서만 된다(Spring이 허용한 화면 주소). 토큰은 다른 주소로 넘기지 않는다.
  url.protocol = "https:";
  url.host = "dev.here-ur.com";
  url.port = "";
  return url.toString();
}
