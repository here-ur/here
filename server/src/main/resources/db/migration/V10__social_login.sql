-- 카카오·구글로 처음 로그인하면 서버가 로그인 계정을 만든다. 기존 계정은 (provider, provider_id)로 찾아 그대로 이어 쓴다.
grant insert (id, banned_until, created_at, updated_at) on auth.users to here_api;
grant insert (id, user_id, provider, provider_id, created_at, updated_at) on auth.identities to here_api;
