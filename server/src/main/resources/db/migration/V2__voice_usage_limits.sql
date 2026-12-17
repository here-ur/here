-- 음성 사용 한도. 예전에는 DB 함수 안에 숫자(300·600·1800)로 박혀 있었다.
-- 관리 화면에서 바꾸면 다음 통화부터 적용된다. 요금과 직결되는 값이라 잘못된 값은 제약으로 막는다.
create table public.voice_usage_limits (
  id smallint primary key default 1 check (id = 1), -- 한 줄짜리 설정
  per_call_seconds integer not null
    check (per_call_seconds between 1 and 300), -- 통화 테이블에 '마감 ≤ 시작 + 5분' 제약이 있어 5분이 최대
  per_day_seconds integer not null check (per_day_seconds >= per_call_seconds),
  per_month_seconds integer not null check (per_month_seconds >= per_day_seconds),
  updated_at timestamptz not null default now()
);
insert into public.voice_usage_limits (id, per_call_seconds, per_day_seconds, per_month_seconds)
values (1, 300, 600, 1800);
