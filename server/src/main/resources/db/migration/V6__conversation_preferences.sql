-- 1) 대화에서 배운 선호(먼저 들어 주기, 존댓말 등). 회원·항목마다 직접 말한 설정 한 줄(bucket = '-infinity')과,
-- 답변 방식에 대한 반응을 한국 날짜마다 한 줄씩 둔다. 원문은 남기지 않고 선호 값만 암호화해 저장한다.
-- 값이 비어 있으면 사용자가 지운 선호다. 행은 남겨서 늦게 도착한 예전 말이 선호를 되살리지 못하게 한다.
-- 반응은 근거가 된 원문이 지워지면(30일) 함께 지워진다. 직접 말한 설정은 원문이 지워져도 남는다.
-- 운영 DB를 복사해 시작하면 이 테이블이 이미 있을 수 있다(열과 제약은 같다).
create table if not exists public.conversation_preferences (
  user_id uuid not null references public.privacy_consents(user_id) on delete cascade,
  preference text not null check (
    preference in ('support', 'suggestions')
    or (preference in ('speech', 'address', 'humor') and bucket = '-infinity'::date)),
  bucket date not null,
  source_id uuid not null,       -- 근거가 된 원문
  source_batch uuid not null,    -- 그 원문의 대화 묶음
  source_at timestamptz not null,
  feedback_source_id uuid generated always as (case when bucket <> '-infinity'::date then source_id end) stored,
  encrypted_value text,
  key_version smallint,
  check ((encrypted_value is null and key_version is null)
    or (encrypted_value is not null and length(encrypted_value) between 40 and 256
      and key_version is not null and key_version > 0)),
  primary key (user_id, preference, bucket),
  foreign key (user_id, feedback_source_id) references public.conversation_messages(user_id, id) on delete cascade
);
create index if not exists conversation_preferences_feedback_source
  on public.conversation_preferences(user_id, feedback_source_id) where feedback_source_id is not null;

-- 2) 동의를 철회하면 선호를 지우는 일은 Java(MemoryConsentServiceImpl)가 한다.
drop trigger if exists erase_revoked_conversation_preferences on public.privacy_consents;
