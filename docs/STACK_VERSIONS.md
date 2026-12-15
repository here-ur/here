# 기술 스택 버전 표

언어·프레임워크·DB·이미지의 버전과 지원 종료일.

- 운영에는 LTS나 지원 기간이 넉넉한 버전만 쓴다. 갓 나온 `.0` 버전은 패치가 한두 번 나온 뒤에 올린다.
- 항상 그 버전의 최신 패치를 쓴다. 보안 수정은 패치로 나온다.
- 지원 종료 6개월 전에 다음 버전으로 올린다.
- 버전을 바꾸는 PR은 이 표도 같이 고친다.

## 백엔드 (`server/`)

| 구분 | 버전 | 지원 종료 | 비고 |
|---|---|---|---|
| Java | 21 LTS (Temurin) | 2031-09 이후 | 17보다 지원이 길다 |
| Spring Boot | 4.1.3 (`server/build.gradle`) | 2027-07 | 3.5·4.0은 무료 지원이 끝났거나 곧 끝난다 |
| Gradle | 9.9.4 (`server/gradle/wrapper`) | — | |
| Lombok | Spring Boot가 관리하는 버전 | — | getter·equals·toString만 (setter 금지) |
| 이미지 | `eclipse-temurin:21-jdk`(빌드) · `21-jre`(실행) | Java 21과 같음 | `server/Dockerfile` |

## DB

| 구분 | 지금 | 옮긴 뒤 | 지원 종료 |
|---|---|---|---|
| PostgreSQL | 17 (Supabase) | 18 | 17: 2029-11 · 18: 2030-11 |
| pgvector | Supabase 제공 | 0.8.x 최신 | — |
| pg_cron | Supabase 제공 | 최신 (Postgres 18 지원 확인 후 설치) | — |

## 화면

| 구분 | 버전 | 비고 |
|---|---|---|
| Next.js | 16.4.6 | |
| React | 19.3.0 | |
| Node.js | 24 | CI와 같게. 23에서는 일부 DB 테스트가 멈춘다 |
| @supabase/supabase-js | ^2.118 | 로그인을 Spring으로 옮기면 뺀다 |

서버 환경(컨테이너 구성, 터널)은 인프라 저장소에서 관리한다.
