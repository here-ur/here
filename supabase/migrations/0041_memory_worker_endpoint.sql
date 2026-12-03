-- 대화 요약(0019)·밤 기억 정리(0022) 작업 주소를 파일에 박지 않고 설정 칸에서 읽는다.
-- 0019·0022는 주소가 here-dev로 고정돼 있어 운영(here-prod)에는 적용하지 않았다(docs/PROD_RELEASE.md).
-- 이 파일은 dev·운영 어디에나 같은 내용으로 적용한다.
--   - 이미 0019 작업이 돌던 DB(here-dev)는 기존 주소(here-dev.vercel.app)를 그대로 채워 멈추지 않게 한다.
--   - 처음 만드는 DB(here-prod)는 비워 두고, 기억 기능을 켤 때 따로 넣는다:
--       update public.memory_worker_config set base_url = 'https://here-prod.vercel.app';
--   - 주소가 비어 있으면 두 dispatch 함수는 아무것도 보내지 않는다(0을 돌려줌).
-- 대화 내용·서비스 키는 보내지 않는다. 작업마다 발급한 일회용 토큰만 보낸다(0018·0021과 같음).
begin;
set local lock_timeout = '5s';

-- pg_net은 0019(dev)·운영 반영 때 이미 켰다. PGlite 테스트처럼 확장이 없는 곳에서는 건너뛴다.
do $$ begin
  if exists (select 1 from pg_available_extensions where name = 'pg_net') then
    create extension if not exists pg_net with schema extensions;
    revoke all on schema net from public,anon,authenticated;
    revoke all on all tables in schema net from public,anon,authenticated;
    revoke all on all sequences in schema net from public,anon,authenticated;
    revoke all on all functions in schema net from public,anon,authenticated;
  end if;
end $$;

create table public.memory_worker_config (
  singleton boolean primary key default true check (singleton),
  base_url text check (base_url ~ '^https://[a-z0-9-]+\.vercel\.app$')
);
insert into public.memory_worker_config (singleton, base_url)
values (true, case when to_regproc('public.dispatch_conversation_work') is not null then 'https://here-dev.vercel.app' end);
alter table public.memory_worker_config enable row level security;
revoke all on public.memory_worker_config from public, anon, authenticated;

create or replace function public.dispatch_conversation_work() returns integer
language plpgsql security definer set search_path='' as $$
declare job record; request bigint; dispatched integer:=0; base text;
begin
 select base_url into base from public.memory_worker_config;
 if base is null then return 0; end if;
 for job in select * from public.issue_conversation_work() loop
  select net.http_post(
   url:=base||'/api/internal/conversation-worker',
   headers:=jsonb_build_object('Content-Type','application/json','Authorization','Bearer '||job.token),
   body:='{}'::jsonb,timeout_milliseconds:=60000) into request;
  update public.conversation_worker_runs set request_id=request where id=job.run_id;
  dispatched:=dispatched+1;
 end loop;
 return dispatched;
end;$$;
revoke all on function public.dispatch_conversation_work() from public,anon,authenticated;

create or replace function public.dispatch_context_work() returns integer
language plpgsql security definer set search_path='' as $$
declare job record; dispatched integer:=0; base text;
begin
 select base_url into base from public.memory_worker_config;
 if base is null then return 0; end if;
 for job in select * from public.issue_context_work() loop
  perform net.http_post(url:=base||'/api/internal/context-worker',
   headers:=jsonb_build_object('Content-Type','application/json','Authorization','Bearer '||job.token),
   body:='{}'::jsonb,timeout_milliseconds:=60000);
  dispatched:=dispatched+1;
 end loop;
 return dispatched;
end;$$;
revoke all on function public.dispatch_context_work() from public,anon,authenticated;

-- 같은 이름이면 다시 등록해도 하나만 남는다. 주소가 비어 있는 동안은 돌아도 아무 일도 하지 않는다.
-- PGlite 테스트처럼 pg_cron이 없는 곳에서는 등록을 건너뛴다.
do $$ begin
  if exists (select 1 from pg_extension where extname = 'pg_cron') then
    perform cron.schedule('here-conversation-worker','*/5 * * * *','select public.dispatch_conversation_work()');
    -- UTC 18:00–20:55 = Asia/Seoul 03:00–05:55.
    perform cron.schedule('here-context-maintenance','*/5 18-20 * * *','select public.dispatch_context_work()');
  end if;
end $$;
commit;
