-- 음성 통화를 시작할 때 쓰는 시간. 예전에는 DB 함수(reserve_voice_usage, prepare_voice_usage) 안에 숫자(60·20)로 박혀 있었다.
alter table public.voice_usage_limits
  add column reservation_seconds integer not null default 60
    check (reservation_seconds between 1 and 300), -- 예약 유지 시간(통화 생성 포기 기준에도 씀)
  add column preparation_seconds integer not null default 20
    check (preparation_seconds between 1 and 300); -- OpenAI가 통화 시작을 알릴 때까지 기다리는 시간
