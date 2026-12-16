begin;

-- One durable explicit row per dimension; up to one temporary observation per KST day.
-- Only the short encrypted preference is retained. Feedback disappears with the raw source.
create table public.conversation_preferences (
  user_id uuid not null references public.privacy_consents(user_id) on delete cascade,
  preference text not null check (preference in ('support', 'suggestions')),
  bucket date not null,
  source_id uuid not null,
  source_batch uuid not null,
  source_at timestamptz not null,
  feedback_source_id uuid generated always as (case when bucket <> '-infinity'::date then source_id end) stored,
  encrypted_value text,
  key_version smallint,
  check ((encrypted_value is null and key_version is null) or
         (encrypted_value is not null and length(encrypted_value) between 40 and 256 and key_version is not null and key_version > 0)),
  primary key (user_id, preference, bucket),
  foreign key (user_id, feedback_source_id) references public.conversation_messages(user_id,id) on delete cascade
);
create index conversation_preferences_feedback_source on public.conversation_preferences(user_id,feedback_source_id)
  where feedback_source_id is not null;
alter table public.conversation_preferences enable row level security;
revoke all on public.conversation_preferences from public, anon, authenticated;
grant select on public.conversation_preferences to authenticated;
create policy own_active_preferences on public.conversation_preferences for select to authenticated using (
  user_id = (select auth.uid()) and (select public.conversation_is_enabled())
  and exists (select 1 from public.members m where m.user_id = (select auth.uid()) and m.withdrawn_at is null)
  and (bucket = '-infinity'::date or bucket between (now() at time zone 'Asia/Seoul')::date - 29 and (now() at time zone 'Asia/Seoul')::date)
);

create function public.save_conversation_with_preferences(p_id uuid, p_messages jsonb, p_fingerprint text, p_changes jsonb)
returns boolean language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := auth.uid();
  signal jsonb;
  source public.conversation_messages%rowtype;
  day_bucket date;
  resumed_at timestamptz;
  preference_changed boolean := false;
begin
  if uid is null then raise exception 'consent_required'; end if;
  perform pg_advisory_xact_lock(hashtextextended(uid::text,0));
  if not public.conversation_is_enabled() or not exists (
    select 1 from public.members where user_id = uid and withdrawn_at is null
  ) then raise exception 'consent_required'; end if;
  if jsonb_typeof(p_changes) is distinct from 'array' or jsonb_array_length(p_changes) not between 1 and 48
     or octet_length(p_changes::text) > 24000 or p_fingerprint is null then raise exception 'invalid_preferences'; end if;

  -- After consent is given again, a delayed outbox must not recreate earlier preferences.
  select c.accepted_at into resumed_at from public.privacy_consents c where c.user_id = uid and exists (
    select 1 from public.privacy_consent_events e where e.user_id = uid and e.event_type = 'revoked'
  );
  perform public.save_conversation_batch(p_id, p_messages, p_fingerprint);
  for signal in select value from jsonb_array_elements(p_changes) loop
    if (signal->>'preference' in ('support','suggestions') and signal->>'kind' in ('explicit','feedback')
        and (signal->>'key_version')::smallint > 0 and length(signal->>'encrypted_value') between 40 and 256) is not true
    then raise exception 'invalid_preference'; end if;
    -- Derive order, date and batch from the saved user message, even if this is a different batch's retry.
    select m.* into source from public.conversation_messages m
    join jsonb_array_elements(p_messages) input on (input->>'id')::uuid = m.id
      and input->>'role' = 'user' and input->>'hash' = m.content_hash
    where m.user_id = uid and m.id = (signal->>'source_id')::uuid and m.role = 'user';
    if not found then
      -- Old version-0 rows have no comparable content HMAC. A retry must acknowledge
      -- the already-saved message without using unverifiable content to learn a preference.
      if exists (
        select 1 from public.conversation_messages m
        join jsonb_array_elements(p_messages) input on (input->>'id')::uuid = m.id
          and input->>'role' = 'user' and (input->>'at')::timestamptz = m.created_at
        where m.user_id = uid and m.id = (signal->>'source_id')::uuid and m.role = 'user'
          and m.content_key_version = 0 and m.content_hash is null
      ) then continue; end if;
      raise exception 'invalid_preference_source';
    end if;
    if source.created_at < resumed_at or source.created_at <= now() - interval '30 days' or exists (
      select 1 from public.conversation_memories cm where cm.user_id = uid and cm.status = 'deleted'
        and cm.source_key = encode(sha256(convert_to('conversation:' || source.batch_id::text, 'UTF8')), 'hex')
    ) then continue; end if;
    day_bucket := case when signal->>'kind' = 'explicit' then '-infinity'::date
      else (source.created_at at time zone 'Asia/Seoul')::date end;
    -- Explicit choices/forget requests invalidate older evidence, including late-arriving retries.
    if day_bucket <> '-infinity'::date and exists (
      select 1 from public.conversation_preferences p where p.user_id = uid
        and p.preference = signal->>'preference' and p.bucket = '-infinity'::date
        and (p.source_at,p.source_id) >= (source.created_at,source.id)
    ) then continue; end if;
    insert into public.conversation_preferences as p(user_id,preference,bucket,source_id,source_batch,source_at,encrypted_value,key_version)
    values (uid,signal->>'preference',day_bucket,source.id,source.batch_id,source.created_at,
      signal->>'encrypted_value',(signal->>'key_version')::smallint)
    on conflict (user_id,preference,bucket) do update set
      source_id = excluded.source_id, source_batch = excluded.source_batch, source_at = excluded.source_at,
      encrypted_value = excluded.encrypted_value, key_version = excluded.key_version
    where (excluded.source_at,excluded.source_id) > (p.source_at,p.source_id);
    if not found then continue; end if;
    preference_changed := true;
    if day_bucket = '-infinity'::date then
      delete from public.conversation_preferences p where p.user_id = uid
        and p.preference = signal->>'preference' and p.bucket <> '-infinity'::date
        and (p.source_at,p.source_id) <= (source.created_at,source.id);
    end if;
  end loop;
  if preference_changed then
    -- Share the snapshot revision used by chat, voice and the context worker. A single
    -- batch may change both dimensions. Keep the existing encrypted summary and key.
    insert into public.chat_context_state as state(user_id,revision) values(uid,1)
    on conflict(user_id) do update set revision=state.revision+1, updated_at=now();
  end if;
  return true;
end; $$;
revoke all on function public.save_conversation_with_preferences(uuid,jsonb,text,jsonb) from public, anon, authenticated;
grant execute on function public.save_conversation_with_preferences(uuid,jsonb,text,jsonb) to authenticated;

-- A voice turn can precede its durable outbox acknowledgment. Compare only the pending IDs,
-- keys and timestamps here. No user text or preference value is written or sent to this read RPC.
create function public.read_conversation_preferences(p_pending jsonb default '[]'::jsonb)
returns table (preference text, kind text, source_id uuid, source_at timestamptz, encrypted_value text, key_version smallint)
language sql stable security invoker set search_path = '' as $$
  with explicit as (
    select p.* from public.conversation_preferences p where p.user_id = (select auth.uid()) and p.bucket = '-infinity'::date
  ), feedback as (
    select p.*,row_number() over (partition by p.preference order by p.bucket desc) as rank
    from public.conversation_preferences p left join explicit e using (preference)
    where p.user_id = (select auth.uid()) and p.bucket <> '-infinity'::date and p.encrypted_value is not null
      and (e.source_id is null or (p.source_at,p.source_id) > (e.source_at,e.source_id))
  ), pending as (
    select distinct on (n.preference) n.preference, n.source_id, n.source_at
    from jsonb_to_recordset(p_pending) as n(preference text, source_id uuid, source_at timestamptz)
    left join explicit e using (preference)
    join public.privacy_consents c on c.user_id = (select auth.uid())
    join public.members m on m.user_id = c.user_id and m.withdrawn_at is null
    where (select public.conversation_is_enabled()) and n.preference in ('support','suggestions')
      and n.source_id is not null and not exists (
        select 1 from public.conversation_messages saved where saved.user_id = c.user_id and saved.id = n.source_id
      )
      and n.source_at > now() - interval '30 days' and n.source_at <= now() + interval '5 minutes'
      and (n.source_at >= c.accepted_at or not exists (
        select 1 from public.privacy_consent_events revoked where revoked.user_id = c.user_id and revoked.event_type = 'revoked'
      ))
      and (e.source_id is null or (n.source_at,n.source_id) > (e.source_at,e.source_id))
    order by n.preference, n.source_at desc, n.source_id desc
  )
  select e.preference,'explicit',e.source_id,e.source_at,e.encrypted_value,e.key_version from explicit e
  union all
  select f.preference,'feedback',f.source_id,f.source_at,f.encrypted_value,f.key_version from feedback f where f.rank <= 2
  union all
  select n.preference,'pending',n.source_id,n.source_at,null::text,null::smallint from pending n;
$$;
revoke all on function public.read_conversation_preferences(jsonb) from public, anon, authenticated;
grant execute on function public.read_conversation_preferences(jsonb) to authenticated;

create function public.erase_revoked_conversation_preferences() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  delete from public.conversation_preferences where user_id = new.user_id;
  return new;
end; $$;
revoke all on function public.erase_revoked_conversation_preferences() from public, anon, authenticated;
create trigger erase_revoked_conversation_preferences after update of revoked_at on public.privacy_consents
for each row when (new.revoked_at is not null) execute function public.erase_revoked_conversation_preferences();

-- Extend the user's explicit forget action. Automatic summary merges also mark memories deleted
-- but must not remove a standing preference. Keep only the watermark to block stale replays.
alter function public.forget_memory(uuid) rename to forget_memory_before_preferences;
revoke all on function public.forget_memory_before_preferences(uuid) from public, anon, authenticated;
create function public.forget_memory(p_id uuid) returns boolean
language plpgsql security definer set search_path = '' as $$
begin
  -- This function already advances the revision once and invalidates old summary jobs.
  if not public.forget_memory_before_preferences(p_id) then return false; end if;
  with recursive targets(id) as (
    select p_id union select l.target_id from public.memory_merge_sources l join targets t on t.id=l.source_id
  ), sources(id) as (
    select id from targets union select l.source_id from public.memory_merge_sources l join sources s on s.id=l.target_id
  ), affected as (
    select cm.source_key from public.conversation_memories cm join sources s using(id) where cm.user_id=auth.uid()
  )
  update public.conversation_preferences p set encrypted_value = null, key_version = null
  where p.user_id = auth.uid() and p.encrypted_value is not null and exists (
    select 1 from affected a where a.source_key = encode(sha256(convert_to('conversation:' || p.source_batch::text,'UTF8')),'hex')
  );
  return true;
end; $$;
revoke all on function public.forget_memory(uuid) from public, anon, authenticated;
grant execute on function public.forget_memory(uuid) to authenticated;

commit;
