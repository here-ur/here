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

-- 로그인 계정(Supabase Auth 복사본). 탈퇴 정리에 쓰는 열만
create table auth.users (id uuid primary key, banned_until timestamptz);

-- 실제 DB처럼 회원은 로그인 계정에 딸린다(계정을 지우면 회원과 회원 데이터가 함께 지워짐)
create table public.members (
  user_id uuid primary key references auth.users(id) on delete cascade,
  invited_by uuid,
  joined_at timestamptz not null default now(),
  nickname text check (nickname is null or char_length(nickname) between 1 and 20),
  gender text check (gender is null or gender in ('female', 'male', 'undisclosed')),
  birth_date date,
  basics_required boolean not null default true,
  withdrawn_at timestamptz
);
-- 테스트 편의: 회원을 넣으면 로그인 계정을 자동으로 만든다(실제 DB에는 없는 트리거)
create function public.test_create_auth_user() returns trigger language plpgsql as $$
begin
  insert into auth.users (id) values (new.user_id) on conflict do nothing;
  return new;
end
$$;
create trigger members_test_create_auth_user before insert on public.members
  for each row execute function public.test_create_auth_user();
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

-- 정리 작업 대상 (here-dev 복사본의 열 중 정리에 쓰는 것과 제약)
create table public.conversation_batches (
  user_id uuid not null references public.members(user_id) on delete cascade,
  id uuid not null,
  created_at timestamptz not null default now(),
  primary key (user_id, id)
);
create table public.conversation_messages (
  user_id uuid not null,
  id uuid not null,
  batch_id uuid not null,
  role text not null check (role in ('user', 'assistant')),
  content text not null,
  created_at timestamptz not null,
  received_at timestamptz not null default now(),
  content_key_version smallint not null default 0,
  content_hash text,
  primary key (user_id, id),
  foreign key (user_id, batch_id) references public.conversation_batches(user_id, id) on delete cascade
);
create table public.activity_days (
  user_id uuid not null references public.members(user_id) on delete cascade,
  day date not null,
  stats jsonb not null default '{}',
  updated_at timestamptz not null default now(),
  primary key (user_id, day)
);
create table public.activity_choices (
  user_id uuid not null references public.members(user_id) on delete cascade,
  kind text not null check (kind in ('seed', 'mine', 'ai', 'tried', 'sky')),
  day date not null,
  primary key (user_id, kind, day)
);
create table public.practice_events (
  user_id uuid not null references public.members(user_id) on delete cascade,
  day date not null,
  practice_id text not null,
  action text not null,
  primary key (user_id, day, practice_id, action)
);
alter table public.conversation_batches enable row level security;
alter table public.conversation_messages enable row level security;
alter table public.activity_days enable row level security;
alter table public.activity_choices enable row level security;
alter table public.practice_events enable row level security;
