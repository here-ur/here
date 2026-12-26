import { isCasualOpening } from '../chat/conversation-opening.ts';
import { extractPreferenceChanges } from '../memory/learned-preferences.ts';
import type { HistoryBatch, HistoryMessage } from '../memory/conversation-history.ts';

export type PendingPreferenceTurn = Pick<HistoryMessage, 'id' | 'at' | 'content'>;

/** One instance per call. The history outbox remains authoritative even while
 * its save is in flight. A successful save removes the batch from the outbox. */
export function livePreferenceTurns(pendingBatches: () => readonly HistoryBatch[]) {
  const candidates = new Map<string, boolean>();
  return {
    record(message: HistoryMessage) {
      if (message.role !== 'user') return;
      const changes = extractPreferenceChanges(message.content);
      if (!changes.length) return;
      candidates.set(message.id, changes.some(c => c.key !== 'support' && c.key !== 'suggestions'));
      if (candidates.size > 16) candidates.delete(candidates.keys().next().value!);
    },
    pending(latestText: string): PendingPreferenceTurn[] {
      const opening = isCasualOpening(latestText);
      if (!candidates.size || !latestText || (opening && ![...candidates.values()].some(Boolean))) return [];
      const byId = new Map<string, HistoryMessage>();
      for (const batch of pendingBatches()) {
        for (const message of batch.messages) {
          if (opening ? candidates.get(message.id) : candidates.has(message.id)) byId.set(message.id, message);
        }
      }
      const rows = [...byId.values()].sort((a, b) => b.at - a.at || b.id.localeCompare(a.id));
      const result: PendingPreferenceTurn[] = [];
      let size = 0;
      for (const {id, at, content} of rows) {
        if (size + content.length > 24_000) break;
        result.push({id, at, content});
        size += content.length;
      }
      return result.reverse();
    },
  };
}
