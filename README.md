# Here!

웹 채팅과 음성 통화의 공통 원칙은 [prompts/here.md](prompts/here.md)에서 수정한다. [채널별 설정과 검증 방법](prompts/README.md)에 원본, TXT 내보내기, 대화 테스트, DB 적용 순서를 정리했다.

AI와 말로 이야기하고, 필요할 때 도움받기에서 실제 사람인 상담사를 살펴보는 앱 (MVP).

홈 하단의 말풍선 버튼은 같은 홈에서 입력창만 펼친다. 메시지를 보내면 홈 안에 말풍선이 나타나며, 닫기(X)·Escape는 말풍선과 입력창을 숨기고 기본 홈으로 돌아간다. 대화와 초안은 다시 열 때 유지한다. 전송할 때 마이크 연결 없이 `/api/chat`을 통해 Runyour AI의 답변을 받는다. 마이크 버튼은 OpenAI Realtime으로 연결하며 같은 홈에서 몽글이를 확대하고 종료(X)·마이크 컨트롤을 펼친다. 몽글이가 먼저 인사하며, 인사 음성 재생이 끝난 뒤 마이크 입력을 연다. 몽글이의 얼굴·몸 동작은 입력·연결 상태를 표현하며 감정을 분석하지 않는다. 파일 첨부(+)와 오른쪽 위 라이브러리 버튼은 홈에서 뺐고, 라이브러리는 메뉴로 들어간다.

도움받기는 매번 상담 안내부터 열리며, 건너뛰기 또는 상담사 둘러보기로 목록에 진입한다. 상담사 카드는 프로필 바텀시트, 이야기하기는 별도 통화 미리보기 화면을 연다. 프로필은 예시 데이터이며 실제 상담 연결·녹음·예약·결제·리포트 공유는 제공하지 않는다. [원본 기획 시트](https://docs.google.com/spreadsheets/d/1ipT7eUM78gbYJlWxezUrxTPejYT98gBZfAfGedI8Ud8/edit?gid=552197863)의 준비 중인 상담 흐름과 현재 구현 범위는 [PRD](docs/PRD.md)에서 구분한다.

화면은 최대 너비 430px의 모바일 프레임을 사용한다. 공통 UI는 **Framework7 React의 iOS 테마**를 기준으로 구현한다. 공통 컴포넌트와 테마 조정은 `src/app/ui/`, 아이콘 매핑은 `src/app/art.tsx`에서 관리한다. 새 화면이나 UI를 수정할 때는 [저장소 작업 지침](AGENTS.md)의 Here UI 항목을 따른다.

```bash
npm install
npm run dev
```

`.env.example`을 참고해 필요한 서버 환경변수를 `.env.local`에 설정한다. 비밀 키는 커밋하거나 `NEXT_PUBLIC_*`로 노출하지 않는다. Supabase publishable key만 브라우저용 공개 키로 사용한다.

### 휴대폰 가입·로그인

가입은 **휴대폰 번호(ID) → 문자 인증 → 비밀번호 설정(8자 이상)** 순서다. 초대코드는 필요 없으며 신규 가입에서는 비밀번호 설정을 건너뛸 수 없다. 기존 회원은 휴대폰 번호와 비밀번호로 로그인한다. 비밀번호가 없거나 잊었다면 로그인 화면에서 문자로 본인 확인을 하고 설정할 수 있다. 로그인 상태에서는 메뉴의 설정에서 비밀번호를 설정할 수 있다. `/api/chat`과 `/api/realtime`의 회원 토큰 확인은 유지한다. Supabase 연결값이 없는 환경에서는 로그인 준비 안내만 표시된다.

1. Supabase 프로젝트를 만든다. Authentication에서 Phone 로그인을 켜고 [SMS 제공업체를 연결](https://supabase.com/docs/guides/auth/phone-login)한다. 최소 비밀번호 길이는 앱과 동일하게 8자로 설정한다. 실제 배포 전에는 문자 발송 제한과 CAPTCHA도 설정한다.
2. Supabase SQL Editor에서 `supabase/migrations/0001_invite_auth.sql`을 실행한다. 운영 `here-prod`(`jtgdmuenwsvjhnugytfa`)와 개발 `here-dev`(`mwjwfumpxdlllikcdvkh`)는 모두 서울 리전이며, 2026-10-31에 `members`·`invite_codes` 테이블과 접근 권한을 적용했다. 미사용 프랑크푸르트 프로젝트는 삭제했다. 개발·운영 데이터는 동기화하지 않는다.
3. `supabase/migrations/0002_invite_three_uses.sql`부터 `0009_disable_invite_signup.sql`까지 순서대로 적용한다. `0008`은 인증된 전화번호의 비밀번호를 Auth가 실제 변경했을 때 `members`를 생성한다. SMS 가입의 임시 해시를 비밀번호 설정 완료로 판단하지 않는다. `0009`는 예전 `redeem_invite`·`invite_available`의 실행 권한을 회수하고 함수 본문도 항상 false를 반환하도록 바꿔 우회 가입을 막는다. 기존 회원·초대 관계·초대 기록은 보존한다.
4. Project URL과 publishable key를 로컬 환경의 `NEXT_PUBLIC_SUPABASE_URL`, `NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY`에 넣고 개발 서버를 재시작한다. 로컬에는 운영이 아닌 `here-dev` 값을 `.env.development.local`에 넣는다. 이 파일은 `.env.local`보다 우선하고 Git에서 제외된다. publishable key는 브라우저 공개용이며, service role/secret key는 브라우저에 넣지 않는다.

### 개발·운영 분리

| 환경 | 브랜치 / Vercel 범위 | Supabase 프로젝트 |
| --- | --- | --- |
| 운영 | `main` / Production | `here-prod` — `jtgdmuenwsvjhnugytfa` |
| 팀 개발 | `dev` 및 작업 브랜치 / Preview | `here-dev` — `mwjwfumpxdlllikcdvkh` |
| 로컬 개발 | `localhost:3000` / Development | `here-dev` — `mwjwfumpxdlllikcdvkh` |

운영 주소는 https://here-prod.vercel.app/ 이고, 개발 고정 주소는 https://dev.here-ur.com/ 이다. 개발 웹의 API와 로그인은 Spring 서버(`api-dev.here-ur.com`)가 맡는다. `here-dev.vercel.app`은 모바일 앱이 부르는 API 때문에 남겨 두었고, 웹으로 열면 개발 고정 주소로 이동한다. 개발 주소는 `dev`의 최신 Preview 배포를 가리킨다. QA 환경은 별도로 만들지 않는다.

2026-10-31에 기존 `here-mauve.vercel.app`과 `dev-here.vercel.app` 연결을 제거했다. 두 주소는 더 이상 앱을 제공하지 않는다. DB와 회원 데이터는 유지한다. 대화·프로필은 브라우저 저장소에 있으므로 새 주소로 자동 이전되지 않으며 재로그인이 필요하다.

`here-dev.vercel.app`만 Vercel 추가 로그인 보호의 예외로 등록했다. 다른 Preview 주소의 보호는 유지한다. 개발 환경의 신규 가입은 초대코드 없이 SMS 인증과 비밀번호 설정으로 진행하며 서버 API 회원 확인은 유지한다. 운영은 별도 배포·DB 반영 전까지 기존 가입 방식을 사용한다.

- 기능 작업은 `dev`에서 분기하고 PR을 `dev`로 병합한다. 개발 사이트에서 확인한 뒤 `dev` → `main` PR을 만들고, 사용자가 운영 반영을 명시적으로 승인했을 때만 병합한다. `main`에 직접 push하거나 개발 배포를 운영으로 Promote하지 않는다.
- Vercel의 Supabase URL·publishable key는 Production과 Preview/Development에 별도 값으로 저장한다. 공개 값은 빌드 시 포함되므로 환경별로 새로 빌드한다. 운영 회원·초대코드를 개발로 복사하거나 개발 테스트 데이터를 운영으로 옮기지 않는다.
- DB 구조 변경은 migration SQL로 기록하고 개발 DB에서 검증한 뒤 승인받아 운영 DB에 별도 적용한다. 코드 배포만으로 DB 변경이 자동 적용되지는 않는다. 지금까지 migration은 모두 SQL Editor로 적용했으므로 CLI migration 이력 동기화 없이 `db push`를 실행하지 않는다.
- migration 파일은 `0001_이름.sql`처럼 네 자리 순번으로 짓고 다음 번호를 이어 붙인다(Supabase CLI는 `숫자_이름.sql`만 읽으므로 점은 쓰지 않는다). 2026-11-03에 날짜형 이름을 순번으로 바꿨으며 SQL 내용은 그대로다.
- 적용 현황(2026-11-14): `here-prod`는 `0001`–`0002`, `here-dev`는 `0001`–`0009`. 새 migration을 적용하면 이 줄을 고친다.
- `0020_member_basics.sql`(새 회원 성별·생년월일, 2026-11-17)은 2026-11-19에 `here-dev`에 적용했고 `here-prod`에는 아직 적용하지 않았다. 적용 전의 DB에서는 앱이 생일·성별을 묻지 않고 넘어가므로 로그인은 막히지 않는다.
- AI 키와 공용 Twilio Verify 계정은 현재 공유한다. DB와 로그인 계정은 분리되지만 외부 API 사용량·문자 비용은 공유한다. 개발에서는 테스트 계정과 테스트 대화만 사용한다.
- 브랜치 보호 정책은 아직 별도 설정하지 않았다. 위 배포 승인 절차는 팀 작업 규칙이다.

프로필과 원문 대화 기록은 현재 **계정별 브라우저 저장소**에 남는다. 로그인 이전에 이 브라우저에 있던 기록은 다른 계정에 자동 연결하지 않는다. 사용자별 요약·임베딩 기억은 개발 파일럿으로 구현 중이며 기존 원문 기록과 별도다. 공용 모델 학습·탈퇴 후 보존/파기는 아직 구현하지 않았다.

### 사용자별 기억·가입 동의 — 개발 파일럿

서울 `here-dev`에 `memory_consents`·`conversation_memories` 테이블과 접근 제어를 추가했다. `MEMORY_ENABLED`는 기본 `false`다. 2026-11-21에 고정 개발 웹(`here-dev.vercel.app`, Preview/dev)과 로컬 개발에서 활성화했다. `0018`·`0019`·`0021`·`0022`·`0023`을 개발 DB에 적용했고, 기억 처리 재시도와 야간 정리 cron을 활성화했다. 운영은 코드로 비활성화한다. 상세 구조·API·검증·배포 조건은 [MEMORY.md](docs/MEMORY.md)와 [CONVERSATION_CONTEXT.md](docs/CONVERSATION_CONTEXT.md)에 정리한다.

기능을 켠 개발 환경에서는 신규·기존 회원 모두 현재 버전의 개인정보·민감정보 항목을 각각 확인해야 대화를 시작한다. 별도 기억 토글은 없다. 텍스트 답변 성공 후 최신 사용자 발언을 Runyour로 요약하고 같은 Runyour API의 `openai/text-embedding-3-large` 1536차원 임베딩으로 저장·검색한다. 두 호출 모두 `RUNYOUR_API_KEY`와 `RUNYOUR_BASE_URL`을 사용하며 DB 모델명은 `text-embedding-3-large`를 유지한다. 동의 화면은 개발용 초안이며 가상 대화만 사용한다. 음성 기억·관리 화면·실제 로그인부터 회상까지의 통합 검증은 남아 있다.

- 글 대화: `RUNYOUR_API_KEY`. 기본 API 주소는 `https://api.runyour.ai/v1`, 모델은 `openai/gpt-6-luna`이다. Responses API(`/responses`)와 `reasoning.effort: medium`으로 추론·함수 도구를 함께 사용한다. `RUNYOUR_BASE_URL`·`CHAT_MODEL`로 변경할 수 있다.
- 음성 대화: `OPENAI_API_KEY`. `REALTIME_MODEL` 기본값은 `gpt-realtime-2.1-mini`다. 글 대화 키와 별도로 설정한다.

글 대화는 JSON 응답을 기다린 후 성공한 사용자 글·답변을 기기 기록에 저장한다. 실패하면 입력을 유지한다. 글에서 음성으로 전환할 때 이전 글 맥락은 새 음성 세션에 자동 전달되지 않는다. 기록은 기기에서 30일간 보관하며, 답변 생성에 필요한 메시지는 서버를 거쳐 Runyour AI로 전달한다.

로컬 작업 중 온보딩을 건너뛰려면 `.env.development.local`에 `NEXT_PUBLIC_SKIP_ONBOARDING=true`를 설정한다.
저장된 프로필이 없으면 기본 몽글이로 홈을 열며, 이 기본 프로필은 저장하지 않는다. 배포 빌드에는 적용되지 않는다.
온보딩을 다시 확인하려면 값을 `false`로 바꾸고 개발 서버를 다시 실행한다. 이미 저장된 프로필이 있다면 메뉴의 "처음부터 다시 하기"로 초기화한다.

프로젝트 규칙과 결정 사항은 [CLAUDE.md](CLAUDE.md)를 보세요.
