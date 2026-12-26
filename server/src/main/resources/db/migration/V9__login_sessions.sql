-- 로그인 세션. 로그인을 Spring으로 옮기면서 Supabase Auth 안에 있던 세션을 우리 표로 관리한다.
-- 한 줄이 기기(브라우저) 하나의 로그인이다. IP와 기기 정보는 저장하지 않는다.
create table public.login_sessions (
  id uuid primary key,
  user_id uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null,
  last_used_at timestamptz not null,
  expires_at timestamptz not null, -- 갱신할 때마다 뒤로 밀린다
  revoked_at timestamptz           -- 로그아웃·탈퇴·도난 의심으로 끊은 시각
);
create index login_sessions_user_id_idx on public.login_sessions (user_id);

-- refresh token. 원문은 저장하지 않고 SHA-256 해시만 둔다. 한 번 쓰면 새 토큰으로 바뀌고, 쓴 토큰은 다시 쓰이는지 보려고 남겨 둔다.
create table public.refresh_tokens (
  token_hash text primary key check (token_hash ~ '^[0-9a-f]{64}$'),
  session_id uuid not null references public.login_sessions(id) on delete cascade,
  created_at timestamptz not null,
  used_at timestamptz
);
create index refresh_tokens_session_id_idx on public.refresh_tokens (session_id, created_at);
