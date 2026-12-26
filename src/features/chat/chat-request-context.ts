import type { Msg } from '../../lib/log.ts';

import { isSoundAnnotation } from './speech-annotation.ts';

function knownTime(value: number | undefined): value is number {
  return typeof value === 'number' && Number.isFinite(value);
}

function startsNewConversation(before: number, after: number) {
  const minutes = (after - before) / 60000;
  return minutes >= 240 || (minutes >= 30 && new Date(before).toDateString() !== new Date(after).toDateString());
}

/** Preserve the ordered queue snapshot. Unknown times carry no evidence of a gap. */
export function chatRequestContext(timeline: Msg[], currentTime?: number) {
  const rows = timeline.filter((message, i) => {
    const typed = /^8e1[01]$/i.test(message.id?.slice(14, 18) ?? '');
    return i === timeline.length - 1 || typed || !isSoundAnnotation(message.content);
  });
  let boundary = 0;
  let previousAt: number | undefined;
  let previousUserAt: number | undefined;
  let gapMinutes: number | undefined;
  let knownCurrent = false;
  for (let i = 0; i < rows.length; i++) {
    const row = rows[i];
    const current = i === rows.length - 1;
    const at = row.at ?? (current ? currentTime : undefined);
    if (!knownTime(at)) continue;
    if ((knownTime(previousAt) && startsNewConversation(previousAt, at))
      || (row.role === 'user' && knownTime(previousUserAt) && startsNewConversation(previousUserAt, at))) {
      boundary = i;
      previousUserAt = undefined;
    }
    if (current) {
      knownCurrent = true;
      if (knownTime(previousAt)) gapMinutes = Math.max(0, Math.floor((at - previousAt) / 60000));
    }
    previousAt = at;
    if (row.role === 'user') previousUserAt = at;
  }
  const messages: Pick<Msg, 'role' | 'content'>[] = [];
  const previousMessages: typeof messages = [];
  let characters = 0;
  for (let i = rows.length - 1; i >= 0; i--) {
    const { role, content } = rows[i];
    if (content.length > 8000 && i !== rows.length - 1) continue;
    if (i < rows.length - 1 && (characters + content.length > 60_000 || messages.length + previousMessages.length >= 60)) break;
    characters += content.length;
    (i < boundary ? previousMessages : messages).unshift({ role, content });
  }
  return { messages, ...(knownCurrent || boundary > 0 ? { previousMessages } : {}), gapMinutes };
}
