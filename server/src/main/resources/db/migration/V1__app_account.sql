-- Spring 앱 계정(here_api) 권한. 앱은 이 계정 하나로 붙고, 누구의 데이터인지는 Java가 확인한다.
-- here_api는 테이블 읽기·쓰기만 할 수 있다(테이블을 만들거나 고치는 건 이 마이그레이션을 돌리는 관리자 계정만).

-- Supabase에서 복사한 테이블은 RLS가 켜져 있다. 앱 계정은 RLS를 거치지 않는다(옛 RLS 규칙은 이관 뒤 정리).
alter role here_api bypassrls;
-- 예전 방식(요청마다 authenticated로 바꾸기)은 쓰지 않는다
revoke authenticated from here_api;

grant usage on schema public to here_api;
grant select, insert, update, delete on all tables in schema public to here_api;
grant usage, select on all sequences in schema public to here_api;

-- 앞으로 마이그레이션(관리자 계정)으로 만드는 테이블도 앱 계정이 바로 쓸 수 있게
alter default privileges in schema public grant select, insert, update, delete on tables to here_api;
alter default privileges in schema public grant usage, select on sequences to here_api;
