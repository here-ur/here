# 설정과 배포

## 설정

| 이름 | 내용 |
|---|---|
| `HERE_AUTH_ISSUER` | 로그인 토큰 발급자 주소(공개 키는 그 아래 `/.well-known/jwks.json`) |
| `HERE_DB_URL` | Postgres JDBC 주소 |
| `HERE_DB_USER` | DB 계정(기본 `here_api`) |
| `HERE_VOICE_WATCH_ENABLED` | 음성 감시 스케줄러(기본 꺼짐, 실제 OpenAI에 붙음) |
| `spring.datasource.password`, `here.openai.api-key` | 비밀값. **파일로만** 받는다 |

- 비밀값은 `/run/secrets/` 아래 파일(파일 이름 = 설정 이름)로 들어온다. 로컬은 `HERE_SECRETS_DIR`로 다른 폴더를 가리킨다.
- 비밀값을 코드·설정 파일·이미지·환경변수에 넣지 않는다.

## 배포

`feat/migration`에 서버 코드가 올라오면 자동 배포(`.github/workflows/deploy-migration.yml`):
테스트 → 맥 미니에서 이미지 빌드 → Flyway로 DB 반영 → API 교체 → 헬스 체크(실패하면 직전 버전으로 되돌림).
서버 환경 설정(compose, 배포 스크립트)은 here-infra 저장소에 있다. 버전은 [docs/STACK_VERSIONS.md](../../docs/STACK_VERSIONS.md).
