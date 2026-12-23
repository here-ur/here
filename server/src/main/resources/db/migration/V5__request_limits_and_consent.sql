-- 1) API 요청 횟수 한도. 예전에는 DB 함수(api_quota_limits) 안에 숫자로 박혀 있었다. 값은 그대로다.
-- 관리 화면에서 바꾸면 다음 요청부터 적용된다. 요금과 직결되는 값이라 잘못된 값은 제약으로 막는다.
create table public.request_limits (
  resource text primary key
    check (resource in ('chat', 'text_request', 'realtime', 'voice_memory', 'home_greeting')),
  per_minute integer not null check (per_minute > 0),
  per_day integer check (per_day >= per_minute), -- 비어 있으면 하루 한도 없음
  updated_at timestamptz not null default now()
);
insert into public.request_limits (resource, per_minute, per_day)
values
  ('chat', 20, 200),           -- AI를 부르는 부가 기능(리포트 표정, 웹 검색)
  ('text_request', 20, null),  -- 글 대화
  ('realtime', 5, null),       -- 음성 통화 시작
  ('voice_memory', 60, 2000),  -- 대화 저장
  ('home_greeting', 10, 100);  -- 홈 인사

-- 2) 동의를 바꿀 때 하던 일(이력 남기기, 철회하면 대화·활동·대화 요약 지우기)을 Java(MemoryConsentServiceImpl)로 옮겼다.
-- 트리거가 남아 있으면 이력이 두 번 쌓인다.
drop trigger if exists memory_consent_audit on public.privacy_consents;
drop trigger if exists erase_conversation_on_withdrawal on public.privacy_consents;
drop trigger if exists erase_activity_on_withdrawal on public.privacy_consents;
drop trigger if exists erase_context_on_withdrawal on public.privacy_consents;
