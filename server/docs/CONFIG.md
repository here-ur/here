# 설정과 배포

## 설정

| 이름 | 내용 |
|---|---|
| `HERE_AUTH_ISSUER` | 로그인 토큰 발급자 주소(공개 키는 그 아래 `/.well-known/jwks.json`) |
| `HERE_WEB_ORIGINS` | 이 서버를 직접 부를 수 있는 화면 주소(쉼표로 여러 개, `*` 금지, 기본 없음. 로그인을 마치면 첫 번째 주소로 돌아간다) |
| `HERE_LOGIN_ENABLED` | 카카오·구글 로그인(기본 꺼짐). 켜려면 아래 세 값, 비밀값 파일 `here.login.kakao.client-secret`·`here.login.google.client-secret`, 서명 키, `HERE_WEB_ORIGINS`가 모두 있어야 한다 |
| `HERE_API_ORIGIN` | 이 서버의 바깥 주소. 카카오·구글 콘솔에 `{주소}/api/auth/callback/kakao`, `/google`을 등록한다 |
| `HERE_KAKAO_CLIENT_ID`, `HERE_GOOGLE_CLIENT_ID` | 카카오 REST API 키, 구글 클라이언트 ID. 카카오는 지금 앱을 그대로 써야 기존 회원이 이어진다 |
| `HERE_DB_URL` | Postgres JDBC 주소 |
| `HERE_DB_USER` | DB 계정(기본 `here_api`) |
| `HERE_VOICE_WATCH_ENABLED` | 음성 감시 스케줄러(기본 꺼짐, 실제 OpenAI에 붙음). 꺼져 있으면 통화를 끊어 줄 수 없어 `/api/live`도 503이다 |
| `HERE_MEMORY_ENABLED` | 기억·대화 기록 기능(Next의 `MEMORY_ENABLED`, 기본 꺼짐). 켜려면 대화 암호화 키가 있어야 한다. 요약·정리 작업은 `HERE_MEMORY_WORKER_ENABLED`로 따로 켠다 |
| `HERE_CLEANUP_ENABLED` | 오래된 기록 정리 일정(대화 원문·활동·탈퇴, 기본 켜짐. 자기 DB만 정리하고 테스트에서는 꺼짐) |
| `spring.datasource.password`, `here.openai.api-key` | 비밀값. **파일로만** 받는다 |

- access token 서명 키(비밀값 파일 `here.auth.signing-key`): `kid`가 있는 P-256 개인 키(JWK 형식). 넣는 순간 Supabase 토큰은 받지 않으므로 로그인 전환 때 `HERE_AUTH_ISSUER`와 함께 바꾼다.
- 기억 작업(대화 요약 5분마다, 기억 정리): `HERE_MEMORY_WORKER_ENABLED=true`일 때만 돈다(기본 꺼짐, 유료 AI라 운영 전환 때 켬). AI 키와 대화 암호화 키가 있어야 한다.
- AI 호출(Runyour, 요약·분석·임베딩): 키는 비밀값 파일 `here.ai.api-key`. 요약 모델은 `HERE_AI_SUMMARY_MODEL`(기본 `openai/gpt-6-luna`, Next의 `MEMORY_SUMMARY_MODEL`), 회원이 기다리는 요청의 모델은 `HERE_AI_CHAT_MODEL`(기본 `openai/gpt-6-luna`, Next의 `CHAT_MODEL`), 주소는 `HERE_AI_BASE_URL`(기본 `https://api.runyour.ai/v1`). 없어도 서버는 뜨고 AI가 필요한 기능을 처음 쓸 때 실패한다.
- 대화 암호화 키(비밀값 파일): `here.crypto.keys.<버전>`(base64 32바이트, 예전 버전도 남김), `here.crypto.hmac-key`, `here.crypto.current-key-version`. 형식은 Next와 같다(`docs/ENCRYPTION.md`). 없어도 서버는 뜨고 암호화가 필요한 기능을 처음 쓸 때 실패한다.
- 비밀값은 `/run/secrets/` 아래 파일(파일 이름 = 설정 이름)로 들어온다. 로컬은 `HERE_SECRETS_DIR`로 다른 폴더를 가리킨다.
- 비밀값을 코드·설정 파일·이미지·환경변수에 넣지 않는다.

## 배포

`feat/migration`에 서버 코드가 올라오면 자동 배포(`.github/workflows/deploy-migration.yml`):
GitHub에서 테스트 → 홈서버용(ARM) 이미지 두 개를 GHCR에 올림(서버 `Dockerfile`, DB 구조 변경 `migrate.Dockerfile`)
→ 홈서버가 1분마다 확인해 가져감 → Flyway로 DB 반영 → API 교체 → 헬스 체크(실패하면 직전 버전으로 되돌림).
GitHub이 홈서버에 명령을 보내는 길은 없다(저장소가 공개여도 외부 PR 코드가 홈서버에서 실행되지 않음).
배포에 쓰는 이미지는 GitHub에서 만든 것뿐이므로, 홈서버에서 직접 빌드해 띄우지 않는다.
서버 환경 설정(compose, 배포 스크립트)은 here-infra 저장소에 있다. 버전은 [docs/STACK_VERSIONS.md](../../docs/STACK_VERSIONS.md).
