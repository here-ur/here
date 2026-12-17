import { HISTORY_DAYS, isUuid } from './conversation-history.ts';
import type { MemoryMessage } from './memory.ts';

export function parseContextMessages(body: unknown): MemoryMessage[] {
  const raw = body as { messages?: unknown } | null;
  if (!raw || !Array.isArray(raw.messages) || raw.messages.length < 1 || raw.messages.length > 30) throw Error('invalid_messages');
  let size = 0;
  const messages = raw.messages.map((m): MemoryMessage => {
    if (!m || !['user', 'assistant'].includes(m.role) || typeof m.content !== 'string' || !m.content.trim() || m.content.length > 8000) throw Error('invalid_message');
    size += m.content.length;
    return { role: m.role, content: m.content };
  });
  if (size > 40000 || messages.at(-1)?.role !== 'user') throw Error('invalid_messages');
  return messages;
}

export type PendingPreferenceTurn = {id: string; at: number; content: string};

/** Pending transcripts can influence only this response. The history endpoint
 * separately validates immutable account messages before it writes any preference. */
export function parsePendingPreferenceTurns(body: unknown, now = Date.now()): PendingPreferenceTurn[] | undefined {
  const raw = (body as {pendingPreferenceTurns?: unknown} | null)?.pendingPreferenceTurns;
  if (raw === undefined) return;
  if (!Array.isArray(raw) || raw.length > 16) throw Error('invalid_pending_turns');
  const seen = new Set<string>();
  let length = 0;
  const turns: PendingPreferenceTurn[] = [];
  for (const row of raw) {
    if (!row || !isUuid(row.id) || !Number.isSafeInteger(row.at) || typeof row.content !== 'string' ||
        row.content.length > 8000 || !row.content.trim()) throw Error('invalid_pending_turn');
    if ((length += row.content.length) > 24000) throw Error('pending_turns_too_large');
    const id = row.id.toLowerCase();
    if (seen.has(id)) throw Error('duplicate_pending_turn');
    seen.add(id);
    if (row.at <= now - HISTORY_DAYS * 86400000 || row.at > now + 300000) continue;
    turns.push({id, at: row.at, content: row.content});
  }
  return turns.sort((a,b) => a.at - b.at || a.id.localeCompare(b.id));
}
