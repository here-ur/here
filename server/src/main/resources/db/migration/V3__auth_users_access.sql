-- 탈퇴 정리 작업(서버 스케줄러)용: 앱 계정이 로그인 계정 표(auth.users)를 조회하고,
-- 탈퇴 확정 때 로그인 차단 표시(banned_until)를 남기고, 보관 기간이 끝나면 지울 수 있게 한다.
-- 계정을 지우면 회원(members)과 회원 데이터가 외래키(on delete cascade)로 함께 지워진다.
grant usage on schema auth to here_api;
grant select, delete on auth.users to here_api;
grant update (banned_until) on auth.users to here_api;
