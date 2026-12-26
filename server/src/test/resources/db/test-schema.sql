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

-- 로그인 계정(Supabase Auth 복사본). 서버가 쓰는 열만
create table auth.users (
  id uuid primary key, banned_until timestamptz, raw_user_meta_data jsonb, created_at timestamptz, updated_at timestamptz
);
create table auth.identities (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  provider text not null,
  provider_id text not null default gen_random_uuid()::text, -- 기본값은 테스트 편의(실제 DB에는 없음)
  created_at timestamptz,
  updated_at timestamptz,
  unique (provider, provider_id)
);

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
create function public.test_create_auth_user() returns trigger language plpgsql security definer as $$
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
  fingerprint text not null default repeat('0', 64), -- 복사본에는 기본값이 없다. 묶음만 필요한 테스트를 위해 둔다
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
  value jsonb not null default 'null', -- 기본값은 테스트에만 있다
  changed_at bigint not null default 0,
  primary key (user_id, kind, day)
);
create table public.practice_events (
  user_id uuid not null references public.members(user_id) on delete cascade,
  day date not null,
  practice_id text not null
    check (practice_id in ('breath', 'good-line', 'water', 'shoulders', 'window', 'thanks', 'one-thing', 'walk')),
  action text not null check (action in ('done', 'later', 'closed')),
  primary key (user_id, day, practice_id, action)
);
alter table public.conversation_batches enable row level security;
alter table public.conversation_messages enable row level security;
alter table public.activity_days enable row level security;
alter table public.activity_choices enable row level security;
alter table public.practice_events enable row level security;

-- 대화 요약 작업 대상 (here-dev 복사본의 열과 제약)
-- pgvector는 테스트 DB에 없어 같은 이름의 글자 형식으로 대신한다('[0.1,...]' 그대로 저장됨)
create schema extensions;
create domain extensions.vector as text;
create table public.consent_versions (
  version text primary key check (char_length(version) between 1 and 50),
  covers_memory boolean not null,
  covers_conversation boolean not null,
  is_current boolean not null default false,
  created_at timestamptz not null default now(),
  check (not covers_conversation or covers_memory)
);
create table public.privacy_consents (
  user_id uuid primary key references public.members(user_id) on delete cascade,
  version text not null references public.consent_versions(version),
  privacy_accepted boolean not null check (privacy_accepted),
  sensitive_accepted boolean not null check (sensitive_accepted),
  accepted_at timestamptz not null default now(),
  revoked_at timestamptz
);
create table public.conversation_memories (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.members(user_id) on delete cascade,
  source_key text not null check (source_key ~ '^[0-9a-f]{64}$'),
  status text not null default 'pending' check (status in ('pending', 'ready', 'skipped', 'failed', 'deleted')),
  summary text not null default '',
  embedding extensions.vector,
  embedding_model text not null default 'text-embedding-3-large' check (embedding_model = 'text-embedding-3-large'),
  summary_model text,
  prompt_version text,
  lease uuid not null default gen_random_uuid(),
  attempts integer not null default 1 check (attempts between 1 and 5),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  reviewed_at timestamptz,
  nightly_reviewed_at timestamptz,
  summary_key_version smallint not null default 0 check (summary_key_version >= 0),
  unique (user_id, source_key),
  check ((status = 'ready' and summary <> '' and embedding is not null) or (status <> 'ready' and summary = '' and embedding is null)),
  check (summary = '' or (summary_key_version = 0 and char_length(summary) <= 902)
    or (summary_key_version > 0 and char_length(summary) between 40 and 5000))
);
alter table public.consent_versions enable row level security;
alter table public.privacy_consents enable row level security;
alter table public.conversation_memories enable row level security;

-- 기억 정리 대상 (here-dev 복사본의 열과 제약)
-- pgvector의 코사인 거리 연산자(<=>)를 글자 형식 벡터로 흉내 낸다(실제 pgvector와 같은 이름·스키마)
create function extensions.test_cosine_distance(a extensions.vector, b extensions.vector) returns double precision
language sql immutable as $$
  select 1 - sum(x * y) / (sqrt(sum(x * x)) * sqrt(sum(y * y)))
  from unnest(string_to_array(trim(both '[]' from a::text), ',')::float8[],
              string_to_array(trim(both '[]' from b::text), ',')::float8[]) as t(x, y)
$$;
create operator extensions.<=> (leftarg = extensions.vector, rightarg = extensions.vector, function = extensions.test_cosine_distance);
create table public.context_worker_runs (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.members(user_id) on delete cascade,
  token_hash text not null unique,
  nightly boolean not null default false,
  created_at timestamptz not null default now(),
  expires_at timestamptz not null default (now() + interval '2 minutes'),
  claimed_at timestamptz,
  completed_at timestamptz,
  revision bigint,
  snapshot jsonb,
  batch_ids uuid[],
  outcome text check (outcome in ('ready', 'failed', 'skipped'))
);
create table public.chat_context_state (
  user_id uuid primary key references public.members(user_id) on delete cascade,
  summary text not null default '',
  revision bigint not null default 0,
  updated_at timestamptz not null default now(),
  summary_key_version smallint not null default 0 check (summary_key_version >= 0),
  check (summary = '' or (summary_key_version = 0 and char_length(summary) <= 2400)
    or (summary_key_version > 0 and char_length(summary) between 40 and 13000))
);
create table public.chat_context_sources (
  user_id uuid not null,
  batch_id uuid not null,
  primary key (user_id, batch_id),
  foreign key (user_id, batch_id) references public.conversation_batches(user_id, id) on delete cascade
);
create table public.memory_merge_sources (
  source_id uuid not null references public.conversation_memories(id) on delete cascade,
  target_id uuid not null references public.conversation_memories(id) on delete cascade,
  primary key (source_id, target_id),
  check (source_id <> target_id)
);
alter table public.context_worker_runs enable row level security;
alter table public.chat_context_state enable row level security;
alter table public.chat_context_sources enable row level security;
alter table public.memory_merge_sources enable row level security;

-- 요청 횟수와 동의 이력 (here-dev 복사본의 열과 제약)
create table public.api_usage_windows (
  user_id uuid not null references public.members(user_id) on delete cascade,
  resource text not null check (resource in ('chat', 'realtime', 'voice_memory', 'home_greeting', 'text_request')),
  window_seconds integer not null check (window_seconds in (60, 86400)),
  window_start bigint not null,
  used integer not null check (used >= 0),
  primary key (user_id, resource, window_seconds)
);
create table public.privacy_consent_events (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.members(user_id) on delete cascade,
  event_type text not null check (event_type in ('snapshot', 'accepted', 'revoked')),
  version text not null references public.consent_versions(version),
  privacy_accepted boolean not null,
  sensitive_accepted boolean not null,
  accepted_at timestamptz not null,
  revoked_at timestamptz,
  recorded_at timestamptz not null default clock_timestamp()
);
alter table public.api_usage_windows enable row level security;
alter table public.privacy_consent_events enable row level security;
