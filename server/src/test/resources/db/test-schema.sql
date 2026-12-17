-- 테스트용 DB: 이관 환경과 같은 역할·auth.uid()·테이블(here-dev 복사본의 구조 그대로)
create role anon nologin;
create role authenticated nologin;
create role here_api login noinherit nocreatedb nocreaterole nobypassrls password 'test';
grant authenticated to here_api;

create schema auth;
create function auth.uid() returns uuid language sql stable as $$
  select coalesce(nullif(current_setting('request.jwt.claim.sub', true), ''),
                  (nullif(current_setting('request.jwt.claims', true), '')::jsonb ->> 'sub'))::uuid
$$;
grant usage on schema auth to anon, authenticated;
grant usage on schema public to anon, authenticated;

create table public.members (user_id uuid primary key, withdrawn_at timestamptz);
alter table public.members enable row level security;
grant select on public.members to authenticated;
create policy members_read_self on public.members for select to authenticated using (user_id = auth.uid());

create table public.voice_usage_sessions (
  id uuid primary key,
  user_id uuid not null references public.members(user_id) on delete cascade,
  token_hash text not null check (token_hash ~ '^[a-f0-9]{64}$'),
  state text not null check (state in ('reserved','creating','active','closing','closed','cancelled')),
  reserved_at timestamptz not null default clock_timestamp(),
  reservation_expires_at timestamptz not null,
  provider_session_id text,
  started_at timestamptz,
  deadline_at timestamptz,
  close_requested_at timestamptz,
  ended_at timestamptz,
  provider_usage_seconds numeric check (provider_usage_seconds >= 0),
  metering_start_confirmed boolean not null default true,
  check (started_at is null or started_at >= reserved_at),
  check (deadline_at is null or started_at is not null and deadline_at >= started_at and deadline_at <= started_at + interval '5 minutes'),
  check (ended_at is null or started_at is not null and ended_at >= started_at),
  check (state not in ('active','closing','closed') or provider_session_id is not null and started_at is not null and deadline_at is not null),
  check (state <> 'closed' or ended_at is not null)
);
create unique index voice_usage_one_open_call on public.voice_usage_sessions(user_id)
  where state in ('reserved','creating','active','closing');
alter table public.voice_usage_sessions enable row level security;

create table public.voice_watch_jobs (
  id uuid primary key default gen_random_uuid(),
  call_id uuid not null references public.voice_usage_sessions(id) on delete cascade,
  token_hash text not null unique check (token_hash ~ '^[a-f0-9]{64}$'),
  created_at timestamptz not null default clock_timestamp(),
  expires_at timestamptz not null default clock_timestamp() + interval '90 seconds',
  claimed_at timestamptz,
  run_until timestamptz,
  attached_at timestamptz,
  heartbeat_at timestamptz,
  finished_at timestamptz,
  outcome text check (outcome in ('closed','handoff','failed'))
);
alter table public.voice_watch_jobs enable row level security;
