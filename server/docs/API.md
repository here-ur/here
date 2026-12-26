# API

## 옮길 때

- **API 계약은 그대로**: 경로, 요청·응답 JSON, 상태 코드, 오류 문구를 Next 쪽과 똑같이. 화면 코드는 고치지 않는다.
- 예외: Next가 한 주소에서 본문의 `action`으로 일을 나누고 **앱 화면이 아직 부르지 않으면**, 일마다 주소와 메서드를 나눈다. 컨트롤러 메서드 하나는 한 가지 일만 하고 `switch`로 갈라지지 않는다.

  | 하는 일 | Next | Spring |
  |---|---|---|
  | 기억 하나 지우기 | `POST /api/memories` `{"action":"forget","id"}` | `DELETE /api/memories/{id}` (본문 없이 204) |
  | 동의 철회 | `POST /api/memories` `{"action":"withdraw_consent"}` | `DELETE /api/memory-consent` (본문 없이 204) |
- PR 하나에 API 하나. PR에 그 API의 Next 코드와 비교한 표를 남기고, 관련 문서도 같이 고친다.

## 로그인

- 모든 경로는 기본으로 로그인이 필요하다. 열린 것은 `/actuator/health`, 로그인 유지 API(`/api/auth/refresh`·`/logout`, 쿠키로 확인), 카카오·구글 로그인(`/api/auth/login/{kakao,google}`과 `/callback/…`, `HERE_LOGIN_ENABLED`일 때만)뿐. `/api/internal/**`는 막혀 있다.
- 로그인한 회원이 필요한 컨트롤러는 매개변수로 `AuthenticatedMember`를 받는다(토큰 검증·회원·탈퇴 확인은 이미 끝남).
- 회원이 아니거나 탈퇴한 사람도 부르는 API(가입 확인·가입·탈퇴·탈퇴 취소)만 `AuthenticatedAccount`를 받는다. 토큰만 확인된 상태라 회원 여부는 서비스가 본다. 경로는 `MemberGateFilter.ACCOUNT_PATHS`에 있다.
- 토큰 발급자는 설정값(`HERE_AUTH_ISSUER`). 서명 키(`here.auth.signing-key`)가 있으면 우리가 발급한 토큰만, 없으면 Supabase 토큰만 받는다.
- access token은 1시간, 앱 메모리에만 둔다. refresh token은 60일(갱신할 때마다 새로 시작), HttpOnly 쿠키로만 주고 DB에는 해시만 둔다. 한 번 쓰면 바뀌고, 쓴 지 10초가 지나 다시 오면 그 세션을 끊는다(`auth/service/LoginSessionServiceImpl.java`).
- 카카오·구글 로그인은 `auth/controller/social/`에 있다(Spring Security OAuth2 Client). 시작 값은 10분짜리 쿠키에 두고, 끝나면 refresh token 쿠키를 심어 앱으로 돌려보낸다. 실패하면 `/auth/callback?login=cancelled|withdrawn|failed`만 붙인다. 카카오·구글의 토큰, 이름, 이메일은 저장하지 않는다.
- 탈퇴하면 모든 기기의 세션을 끊는다. 끝난 세션은 매일 03:30에 지운다(`auth/scheduler/`).
- 화면과 API의 주소가 달라서 브라우저가 부를 수 있는 화면 주소를 `HERE_WEB_ORIGINS`에 적는다. 새 요청 헤더를 쓰면 `SecurityConfig`의 CORS 허용 목록에도 더한다.

## 요청 받기

- 본문은 `@RequestBody XxxRequest`로 받는다. 본문을 직접 읽는 클래스를 만들지 않는다. 형식 415, 크기(16KB) 413, 시간(5초) 408, 틀린 값 400은 공통 코드가 답한다.
- 크기·시간·오류 문구가 다른 API는 요청 클래스에 `@RequestBodyRule`을 붙인다.
- 값 하나만 보면 되는 규칙은 `@Valid`와 `@NotNull` 같은 어노테이션으로, 여러 값을 같이 보는 규칙(합계 글자 수, 겹친 날짜)은 요청 클래스의 `to…` 메서드에 둔다. 컨트롤러가 동의·횟수 확인을 마친 뒤 부른다.
- JSON 값의 종류는 바꿔 읽지 않는다(글자 `"true"`는 `true`가 아니다. `JsonConfig`).
- UUID 글자는 `UuidText.find`로 읽는다.
- 암호화 키가 필요한 API는 `fieldCipher.requireConfigured()`를 부른다.
- 횟수 한도가 있는 API는 `RequestQuota.use(회원 ID, RequestKind.X)`를 부른다. 한도 숫자는 코드가 아니라 `request_limits` 테이블에 있다.
- 기억 기능 API는 `MemoryConsentGate`로 기능이 켜졌는지와 동의를 확인한다.

## 응답

- 컨트롤러는 응답 객체를 그대로 돌려준다. 본문이 없으면 `void`에 `@ResponseStatus(HttpStatus.NO_CONTENT)`.
- `Cache-Control: no-store`는 `SecurityConfig`가 모든 응답에 붙인다. 컨트롤러에서 붙이지 않는다.

## 실패 응답

- 실패는 `throw new BusinessException(ErrorCode.X)` 하나로. 도메인별 예외 클래스를 만들지 않는다.
- DB 연결 끊김 같은 예상 못 한 실패도 Next처럼 API마다 정한 문구로 답한다. 컨트롤러에서 `BusinessException.orElse(e, ErrorCode.X)`로 바꾼다.
- 새 실패는 `common/exception/ErrorCode`에 상태 코드·사용자 문구를 추가한다.
- 응답은 `GlobalExceptionHandler`만 만든다(`{"error": "..."}`). 앱이 실패 종류를 구분해야 하면 `ErrorCode`의 셋째 값으로 `code`를 붙인다(예: `conversation_disabled`). 스택·쿼리·내부 경로를 응답에 넣지 않는다.

## 로그

- 형식: `[작업 이름] 한국어 내용 key=값`. 작업 이름과 내용은 한국어, 값은 영어 키로 붙인다(`count`, `cause`, `reason`, `code`, `max`). 예: `[대화 요약] 실패 cause=AI_UNAVAILABLE`, `[대화 원문 정리] 삭제 count=12`. 작업별로 `grep "\[대화 요약\]"`처럼 걸러 볼 수 있게.
- 원인은 `BusinessException.causeOf(e)`로 남긴다(우리 예외면 오류 코드, 아니면 예외 종류).
- 남기지 않는다: 대화 내용, 이름, 생년월일, 전화번호, 토큰, 키, 회원 ID(원인 메시지에 섞일 수 있어 예외는 종류만).
- 위기 안내(109)와 "진단하지 않는다" 기준은 루트 [CLAUDE.md](../../CLAUDE.md)와 같다.

## 다른 회원 데이터 막기

DB는 회원별로 막아 주지 않는다(앱 계정이 모든 행을 본다). 회원 데이터는 항상 **ID + 로그인한 회원 ID**로 찾고, 회원 ID는 요청 본문이 아니라 로그인 토큰(`AuthenticatedMember`)에서만 가져온다.
남의 데이터는 "없음"으로 답한다(존재 여부를 알려 주지 않게. 상태 코드·문구는 Next와 같게). API마다 아래 테스트를 둔다.

| API 종류 | 테스트 |
|---|---|
| 하나 읽기·고치기·지우기 (`/{id}`) | 다른 회원 ID로 요청하면 "없음", 그 데이터는 그대로. 내 것은 정상 처리 |
| 목록 | 다른 회원 데이터가 섞여 있어도 내 것만 나옴 |
| 만들기 | 본문에 다른 `userId`를 넣어도 무시되고 토큰의 회원으로 저장됨 |
