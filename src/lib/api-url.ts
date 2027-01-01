/** API 서버(Spring)의 주소. 예: https://api.here-ur.com. 공개 값이다. */
const API_ORIGIN = process.env.NEXT_PUBLIC_API_URL ?? "";

export function isApiConfigured(): boolean {
  return Boolean(API_ORIGIN);
}

export function apiUrl(path: `/api/${string}`): string {
  return `${API_ORIGIN}${path}`;
}
