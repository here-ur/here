export type SearchSource = { title: string; url: string };
export type WebSearchResult = { available: boolean; text: string; sources: SearchSource[] };
export const SEARCH_UNAVAILABLE: WebSearchResult = { available: false, text: "검색으로 확인하지 못했어. 최신 정보라고 단정하지 마.", sources: [] };
export const WEB_SEARCH_TOOL = {
  type: "function", name: "search_web", strict: true,
  description: "최신 뉴스·일정·공식 정보 또는 사용자가 찾아달라고 한 공개 정보를 웹에서 확인한다. 개인 기억 조회나 감정 대화에는 사용하지 않는다. 식별정보·개인 사연을 제외한 일반 검색어만 전달한다.",
  parameters: { type: "object", properties: { query: { type: "string", description: "개인정보 없는 짧은 공개 정보 검색어" } }, required: ["query"], additionalProperties: false },
};
export const VOICE_WEB_SEARCH_TOOL = { type: WEB_SEARCH_TOOL.type, name: WEB_SEARCH_TOOL.name, description: WEB_SEARCH_TOOL.description, parameters: WEB_SEARCH_TOOL.parameters };
// A search request or a previous citation does not imply a request for links on this turn.
export function wantsSources(message: string): boolean {
  const text = message.trim().toLowerCase();
  if (/(?:출처|링크|url|자료|원문).{0,14}(?:없이|필요\s*없|말고|빼|제외|생략|하지\s*마|주지\s*마|안\s*(?:줘|알려|보여|해))|(?:no|without|don't include)\s+(?:sources?|links?|citations?|urls?)/.test(text)) return false;
  if (/어디(?:서|에서)\s*(?:봤|본|찾|읽|확인|가져|나온|볼|알았)|(?:근거|정보원)(?:가|는)?\s*(?:뭐|어디|\?)|\b(?:sources?|citations?|references?|links?)\s*\??$|(?:show|send|share|give|provide|include)\b.*\b(?:links?|sources?|citations?|urls?)\b/.test(text)) return true;
  const match = /출처|링크(?!드인)|\burls?\b|공식\s*주소|참고\s*자료|공식\s*(?:문서|사이트|홈페이지)|근거\s*자료|원문/.exec(text);
  if (!match) return false;
  const tail = text.slice(match.index + match[0].length);
  if (/^(?:를|을|에|에서|로)?\s*(?:기준|보고|참고|바탕|찾아서|확인해서|따르면|있는 내용)/.test(tail)) return false;
  return /^(?:[은는도만요]|\s|[?!.~])*$/u.test(tail) ||
    /(?:알려|보여|보내|공유|줘|줄래|주세요|달라|어디|뭐|뭔|있어|제시|붙여|남겨|첨부|포함|밝혀)/.test(tail);
}

// The provider still checks sources. Keep citation markup out of ordinary answers.
export function withoutCitations(text: string): string {
  return text
    .replace(/^[ \t]*(?:#{1,4}\s*)?(?:\*\*)?(?:출처|참고\s*(?:자료|링크)|sources?|references?)(?:\*\*)?\s*[:：][\s\S]*$/im, "")
    .replace(/\[([^\]\n]+)\]\((?:<https?:\/\/[^>\n]+>|https?:\/\/[^\s)]+)\)/gi, "$1")
    .replace(/\(?<?https?:\/\/[^\s<>)]+>?\)?/gi, "")
    .replace(/[ \t]+([.,!?])/g, "$1").trim();
}

export function searchForTurn(result: WebSearchResult, requested: boolean): WebSearchResult {
  if (!result.available || requested) return result;
  const text = withoutCitations(result.text);
  return text ? { available: true, text, sources: [] } : SEARCH_UNAVAILABLE;
}

export function parseSearchQuery(value: unknown): string | null {
  if (!value || typeof value !== "object" || Array.isArray(value)) return null;
  const body = value as Record<string, unknown>;
  if (Object.keys(body).some(k => k !== "query") || typeof body.query !== "string") return null;
  const query = body.query.trim();
  if (!query || query.length > 300 || /[\u0000-\u001f\u007f]/.test(query)) return null;
  // Common direct identifiers. Not a complete anonymisation guarantee; prompt rules also apply.
  if (/[\w.+-]+@[\w.-]+\.[a-z]{2,}|(?:\+?82[- ]?|0)1[016789][- ]?\d{3,4}[- ]?\d{4}|\b\d{6}[- ]?[1-4]\d{6}\b|(?:Bearer\s|sk-|runyour-v1-)|https?:\/\//i.test(query)) return null;
  return query;
}

export function safeSearchSource(value: unknown): SearchSource | null {
  if (!value || typeof value !== "object") return null;
  const source = value as Record<string, unknown>;
  if (typeof source.url !== "string" || source.url.length > 2000 || typeof source.title !== "string") return null;
  try {
    const url = new URL(source.url);
    if (url.protocol !== "https:" || url.username || url.password || !url.hostname.includes(".") || /^(localhost|127\.|10\.|192\.168\.|169\.254\.|\[)/i.test(url.hostname)) return null;
    url.searchParams.delete("utm_source");
    return { title: source.title.replace(/[\[\]<>\r\n]/g, "").slice(0, 120) || url.hostname, url: url.href };
  } catch { return null; }
}

export function searchCitations(sources: SearchSource[], existingText = ""): string {
  const clean = sources.map(safeSearchSource).filter((s): s is SearchSource => Boolean(s));
  const unique = [...new Map(clean.map(s => [s.url, s])).values()].filter(s => !existingText.includes(s.url)).slice(0, 5);
  return unique.length ? "\n\n출처: " + unique.map(s => `[${s.title}](<${s.url.replace(/[<>]/g, c => encodeURIComponent(c))}>)`).join(" · ") : "";
}
