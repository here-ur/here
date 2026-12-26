import type { SupabaseClient } from '@supabase/supabase-js';
import { userCipher, type UserCipher } from '../../lib/conversation-cipher.ts';
import {
  extractPreferenceChanges, extractPreferenceFeedback, isLearnedPreferences, preferenceKeys,
  type LearnedPreferences, type PreferenceChange,
} from './learned-preferences.ts';

type Member = { userId: string; supabase: SupabaseClient };
type Message = { id: string; role: string; content: string; at: string | number };
type SignalKind = 'explicit' | 'feedback';
type Row = {
  preference: keyof LearnedPreferences;
  kind: SignalKind | 'pending';
  source_id: string;
  source_at: string;
  encrypted_value: string | null;
  key_version: number | null;
};

export async function saveConversationWithPreferences(
  member: Member, batchId: string, messages: readonly Message[], cipher: UserCipher,
) {
  const plain = messages.map(message => ({...message, at: new Date(message.at).toISOString()}));
  const encrypted = cipher.encryptBatch(plain);
  const args = {p_id: batchId, p_messages: encrypted.messages, p_fingerprint: encrypted.fingerprint};
  const changes = plain.flatMap(message => {
    if (message.role !== 'user') return [];
    const encode = (change: PreferenceChange, kind: SignalKind) => {
      const payload = change.value === null ? {} : {[change.key]: change.value};
      const field = cipher.encryptPreference(change.key, kind, message.id, JSON.stringify(payload));
      return {preference: change.key, kind, source_id: message.id, encrypted_value: field.value, key_version: field.keyVersion};
    };
    return [
      ...extractPreferenceChanges(message.content).map(change => encode(change, 'explicit')),
      ...extractPreferenceFeedback(message.content).map(change => encode(change, 'feedback')),
    ];
  });
  const save = (rows: typeof changes) => rows.length
    ? member.supabase.rpc('save_conversation_with_preferences', {...args, p_changes: rows})
    : member.supabase.rpc('save_conversation_batch', args);
  const result = await save(changes);
  // Some web deployments still have only the encrypted batch RPC. A missing
  // function is a pre-execution failure. Reuse the ciphertext and batch ID.
  if (changes.length && (result.error?.code === 'PGRST202' ||
    (result.error?.code === '42883' && result.error.message.includes('save_conversation_with_preferences')))) {
    return await save([]);
  }
  // The pre-20261215 RPC rejects unknown dimensions and rolls back the message too.
  // During a staggered rollout still save the encrypted turn and the two older keys.
  // Never downgrade on consent, source validation, transport or other failures.
  if (result.error?.code === 'P0001' &&
    (result.error.message === 'invalid_preference' ||
      (changes.length > 48 && result.error.message === 'invalid_preferences'))) {
    const legacy = changes.filter(row => row.preference === 'support' || row.preference === 'suggestions');
    if (legacy.length < changes.length) {
      console.warn('conversation_boundaries_migration_required');
      return await save(legacy);
    }
  }
  return result;
}

/** The database returns one explicit setting and at most two recent, distinct
 * feedback dates after it per key, all from a single consistent snapshot. */
export async function readLearnedPreferences(
  member: Member, signal?: AbortSignal, pending: readonly {id: string; content: string; at: number}[] = [],
): Promise<LearnedPreferences> {
  const pendingChanges = pending.flatMap(message => extractPreferenceChanges(message.content).map(change => ({
    change, sourceId: message.id.toLowerCase(), at: new Date(message.at).toISOString(),
  })));
  const args = pendingChanges.length ? {p_pending: pendingChanges.map(({change, sourceId, at}) => ({
    preference: change.key, source_id: sourceId, source_at: at,
  }))} : {};
  const query = member.supabase.rpc('read_conversation_preferences', args);
  const { data, error } = await (signal ? query.abortSignal(signal) : query);
  if (error) {
    if (['PGRST202', '42883'].includes(error.code)) return {};
    throw error;
  }
  if (!data?.length) return {};
  const cipher = userCipher(member.userId);
  const result: LearnedPreferences = {};
  for (const key of preferenceKeys) {
    const rows = (data as Row[]).filter(row => row.preference === key);
    const acceptedPending = rows.find(row => row.kind === 'pending');
    if (acceptedPending) {
      const change = pendingChanges.find(item => item.sourceId === acceptedPending.source_id && item.change.key === key)?.change;
      if (change?.value) Object.assign(result, {[key]: change.value});
      continue; // A pending forget request must suppress both stored settings and inferred evidence.
    }
    const decode = (row: Row): LearnedPreferences => {
      if (row.encrypted_value === null || row.key_version === null) return {};
      const plain = cipher.decryptPreference(key, row.kind, row.source_id, row.encrypted_value, row.key_version);
      const value: unknown = JSON.parse(plain);
      if (!isLearnedPreferences(value) || Object.keys(value).some(field => field !== key)) {
        throw new Error('invalid_preference');
      }
      return value;
    };
    const explicit = rows.find(row => row.kind === 'explicit');
    try {
      const setting = explicit && decode(explicit);
      if (setting?.[key]) {
        Object.assign(result, setting);
        continue;
      }
      if (key !== 'support' && key !== 'suggestions') continue;
      const observations = rows.filter(row => row.kind === 'feedback').map(decode);
      if (observations.length === 2 && observations[0][key] && observations[0][key] === observations[1][key]) {
        Object.assign(result, observations[0]);
      }
    } catch {
      // An undecryptable row cannot supply a setting or authorize fallback evidence for this key.
    }
  }
  return result;
}
