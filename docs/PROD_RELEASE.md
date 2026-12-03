# 운영 반영 준비 (dev → main, here-prod)

작성: 2026-12-02. 상태: **준비 중 — 운영 DB·Vercel Production·main은 아직 아무것도 바꾸지 않았다.** 각 단계는 실행 전에 따로 승인받는다(CLAUDE.md 브랜치 규칙).

- 범위: `origin/main`보다 `origin/dev`가 223커밋 앞섬(마지막 dev 병합 #66 글 무제한). main → dev 방향의 차이는 없다.
- 마이그레이션: 저장소의 0004~0040과 `20261128121308_member_gender_undisclosed`(41개 파일). 운영에 무엇이 이미 있는지는 아직 모른다(문서상 0003은 운영 미적용, 로그인·초대는 "개발/운영 적용"으로만 적혀 있음).

## 1. 운영 DB 현황 확인 (읽기 전용)

here-prod의 SQL Editor에서 [`scripts/prod-migration-check.sql`](../scripts/prod-migration-check.sql)을 실행한다. 아무것도 바꾸지 않는다. 결과의 `applied = false`인 파일이 적용 대상이고, 마지막 두 줄에 켜진 확장과 회원 수가 나온다.

이 SQL은 PGlite에 마이그레이션을 0001까지, 0030까지, 전부 적용한 세 경우로 판정을 검증했다(PGlite에는 pg_cron이 없어 크론 파일만 확인하지 못함). 이름이 바뀐 객체(0005 → 0024의 `privacy_consent_events`, 0008 → 0011에서 지운 `register_phone_member`)도 적용됨으로 본다.

**2026-12-02 운영 결과: `0001`·`0002`만 적용됨, 나머지 41개 모두 미적용.** 운영 DB는 초대코드 가입 시절 그대로다. 그래서 적용 대상은 0003부터 끝까지에서 0019·0022를 뺀 **38개**다(처음에 39개로 잘못 셌다).

**운영과 같은 상태로 미리 돌려 봄(PGlite)**: 0001·0002 적용 → 기존 회원 2명(한 명은 다른 회원의 초대)과 초대코드를 넣음 → pg_cron·pg_net·Vault를 흉내 낸 뒤 39개를 이름순으로 적용. 모두 에러 없이 적용됐고, 점검 SQL은 0019·0022만 미적용으로 보였다. 기존 회원은 그대로 남고 `basics_required = false`(기존 회원에게는 성별·생일을 묻지 않음), `nickname`·`withdrawn_at`은 비어 있다. 크론은 `here-conversation-retention`·`here-withdrawn-purge`·`here-withdrawal-finalize`·`here-voice-watch`가 등록됐다(0040의 에러 기록 정리 크론은 pg_cron이 실제로 있을 때만 등록되므로 운영에서 확인). 흉내 낸 확장이라 크론의 실제 실행·Vault 읽기는 검증하지 못했다.

**적용과 배포 사이의 공백**: 지금 main 코드는 초대코드 가입(`invite_available`·`redeem_invite`)을 쓰는데 0009가 이 함수들을 막는다. 마이그레이션을 적용한 순간부터 main을 병합·배포할 때까지 운영 가입이 안 된다. 실제 사용자가 없는 지금은 괜찮지만, 적용 직후 바로 병합할 수 있게 PR 승인을 먼저 받아 둔다. 또 새 코드는 카카오·구글·이메일로 로그인하므로 운영 Supabase Auth 제공자 설정(5번)도 배포 전에 마쳐야 한다.

### 2026-12-02 관리 API로 다시 확인 (here-prod 전용 토큰, here-dev는 403)

- 점검 SQL 결과는 위와 같다: `0001`·`0002`만 적용, 회원 3명.
- 확장: `pgcrypto`·`supabase_vault`만 켜져 있다. `pg_cron`·`pg_net`·`vector`는 설치 가능(미설치). 0003·0013이 `vector`·`pg_cron`을 직접 켠다.
- **pg_net 주의**: pg_net을 켜고 `net` 스키마 권한을 막는 부분은 `0019`에만 있다. 0019를 빼면 `0033`·`0035`의 음성 감시가 `net.http_post`를 부르지 못한다. 그래서 운영에서는 0033 앞에서 0019의 앞부분(확장 생성과 `revoke` 네 줄)만 따로 실행하고, 개발 주소로 보내는 `dispatch_conversation_work`와 크론은 만들지 않는다.
- **백업 없음**: 백업 목록이 비어 있고 PITR도 꺼져 있다. 적용 전에 `public` 테이블(`members`·`invite_codes`) 내용을 읽기 전용으로 받아 로컬에 남긴다. Auth 사용자는 마이그레이션이 건드리지 않는다.
- **Auth**: `site_url = https://here-prod.vercel.app`, 이메일·휴대폰 켜짐, 카카오·구글 **꺼짐(키 없음)**, 비밀번호 최소 **6자**(dev는 8자), 리디렉트 허용 목록 비어 있음. 새 코드의 카카오·구글 버튼은 공급자가 꺼져 있으면 "준비 중" 안내를 띄우고, 이메일 로그인은 지금 설정으로도 된다.

## 2. 마이그레이션 적용 순서와 운영용 주의

파일 이름 순서대로 적용하되 아래를 지킨다.

| 파일 | 운영에서 할 일 |
|---|---|
| 0013·0026·0028·0033·0040 | **pg_cron**이 필요하다. 0019·0033·0035는 **pg_net**, 0035는 **Vault**를 쓴다. 적용 전에 운영 대시보드에서 확장을 켠다. |
| **0019 `conversation_worker_cron`** | **그대로 적용하면 안 된다.** 작업 주소가 `https://here-dev.vercel.app/...`로 고정돼 있어 운영 DB의 대화 요약 작업이 개발 서버로 간다. 운영은 기억 기능이 코드에서 꺼져 있으므로(`lib/memory.ts`: `VERCEL_ENV === "production"`이면 항상 꺼짐) **운영에는 적용하지 않고 건너뛰는 것을 제안**한다. 나중에 운영에서 기억을 켤 때 운영 주소로 바꾼 별도 파일을 만든다. |
| **0022 `context_worker_cron`** | 0019와 같은 문제(`here-dev` 주소). 같은 이유로 운영에서는 건너뛴다. |
| 0031 두 파일 | 번호가 겹친다. 이름순(`0031_consent_copy_revision` → `0031_voice_usage_ledger`)으로 적용한다. consent 파일은 0024의 `consent_versions`가 있어야 한다. 버전 이름에 `dev`가 들어 있지만(`2026-11-28-dev-v3`) 운영에서는 기억이 꺼져 있어 동의를 묻지 않으므로 화면 영향은 없다. |
| 0030 `field_encryption` | 암호화 코드보다 **먼저** 적용한다. 운영은 이 테이블들이 이번에 처음 생기므로 기존 평문 변환(`encrypt-existing-data.mts`)은 필요 없다. |
| 0031·0033·0035 (음성 한도) | 적용만으로는 음성 감시가 켜지지 않는다. 아래 3번의 DB 설정을 따로 넣어야 한다. |

## 3. 음성 한도를 운영에서 켜는 데 필요한 설정

`VOICE_QUOTA_ENABLED`가 `true`가 아니거나 `VOICE_CONTROL_SECRET`이 없으면 음성 연결 자체가 막힌다(`lib/voice-quota.ts`의 `voiceQuotaUnavailable`). 지금 main은 옛 `/api/realtime` 임시 키 방식이고(dev에서는 410으로 막음), dev를 병합하면 아래 설정 전까지 **운영 음성이 꺼진다.**

1. 운영용 새 `VOICE_CONTROL_SECRET`(64자리 16진수, dev와 다른 값)을 만든다.
2. 운영 DB `public.voice_control_authority.token_hash`에 그 값의 sha256(hex)을 넣는다.
3. 운영 DB `public.voice_watch_config`에 `endpoint = 'https://here-prod.vercel.app/api/internal/voice-watch'`, `enabled = true`. 운영 배포에 Vercel 보호(Deployment Protection)가 없으면 `bypass_secret_id`는 비워 둔다.
4. 아래 Vercel 변수를 넣고 배포한 뒤 실제 통화 1회로 시작 확인·5분 종료·DB 정산을 본다(dev에서 한 검증과 같은 방식).

## 4. Vercel Production 환경변수

지금 Production에 있는 것: `NEXT_PUBLIC_POSTHOG_KEY`, `NEXT_PUBLIC_SUPABASE_URL`, `NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY`, `OPENAI_API_KEY`, `RUNYOUR_API_KEY`. (이름만 확인, 값은 보지 않음)

| 변수 | 값 | 비고 |
|---|---|---|
| `DATA_ENCRYPTION_KEY_1` | `openssl rand -base64 32` | **새 값**, Sensitive. 잃으면 복구 불가 → 먼저 비밀번호 관리자에 백업 |
| `DATA_ENCRYPTION_KEY_CURRENT` | `1` | |
| `DATA_HMAC_KEY_1` | `openssl rand -base64 32` | 암호화 키와 다른 값, Sensitive |
| `VOICE_QUOTA_ENABLED` | `true` | 3번 DB 설정 뒤 |
| `VOICE_WATCH_ENABLED` | `true` | 3번 DB 설정 뒤 |
| `VOICE_CONTROL_SECRET` | 3-1의 값 | Sensitive |

`MEMORY_ENABLED`는 넣지 않는다(운영에서는 코드가 무시한다). 모델 변수(`CHAT_MODEL`, `LIVE_MODEL` 등)는 코드 기본값을 쓴다. 키가 없으면 대화 저장 경로는 평문 대신 503을 돌려주지만, 운영은 대화 기록이 꺼져 있어 영향 범위는 작다. 그래도 같이 넣는다.

## 5. 운영 Supabase Auth (확인 필요, 이 컴퓨터에서는 보지 못함)

- 카카오·구글 로그인 제공자와 리디렉트 주소(`here-prod.vercel.app`)
- 비밀번호 최소 길이 8자(dev는 2026-11-14 적용)
- 탈퇴 확정 뒤 `banned_until` 차단이 동작하는지(0028 크론)

## 6. 팀·법무 확인이 남은 것

- 기억 동의 문구가 개발용 초안(운영은 기억이 꺼져 있어 노출되지 않음)
- 탈퇴 후 1년 보관(임시 정책), 7일 유예
- 리포트에서 AI가 표정 이름을 붙이는 것("진단하지 않는다" 기준)
- 성별·생년월일 수집 목적·보관 기간, 만 14세 미만 처리
- 개인정보 처리방침: PostHog(미국) 사용 기록, 에러 기록(`app_errors`, 30일)
- 리포트 편지는 꺼져 있음(`LETTER_READY = false`) — 그대로 둔다

## 7. 진행 순서

1. ~~1번 점검 SQL 결과 공유 → 적용 목록 확정~~ (2026-12-02 완료: 0003~0040·`20261128…` 중 0019·0022 제외 38개)
2. ~~운영 DB 백업~~(백업 기능이 없어 public 데이터·함수를 로컬 파일로 받음), 운영 확장(pg_cron·pg_net·Vault) 켜기, Auth 제공자 설정(5번)
3. ~~Vercel Production 변수(4번) 미리 등록~~ (2026-12-02 완료: 6개 등록, 키 3개는 Sensitive. 새 값은 한 번만 만들어 로컬 백업 파일에 두었고 비밀번호 관리자로 옮긴 뒤 지운다. 3번 음성 DB 설정의 `token_hash`는 이 `VOICE_CONTROL_SECRET`으로 만든다) — 지금 main 코드는 이 변수를 읽지 않으므로 먼저 넣어도 영향 없음 — **승인 후**
4. `dev → main` PR을 열고 승인 2명·`test`·`build`까지 받아 둔다(병합은 아직)
5. ~~운영 DB에 38개 적용~~ (2026-12-02 완료, 아래 기록) — 이제 6번을 서둘러야 한다
6. main 병합 → Vercel Production 배포
7. 음성 DB 설정(3번) — **승인 후**. 이 전까지 운영 음성은 꺼져 있다
8. 운영 확인: 로그인·가입, 온보딩, 글 대화, 음성 1회(시작·종료·정산), 리포트, 설정 이름 바꾸기, 탈퇴 신청·취소

## 되돌리기

- 앱만 되돌릴 때: 0030 이후 운영에 쌓인 암호문은 옛 코드가 읽지 못한다. 운영은 대화 기록이 꺼져 있어 암호문이 거의 없지만, 되돌리기 전에 `content_key_version > 0` 행 수를 확인한다.
- 마이그레이션은 되돌리는 파일이 없다. 적용 전에 운영 DB 백업(PITR 또는 수동 백업) 시점을 확인한다.

## dev → main PR 본문 초안

> 위 1~5번을 마친 뒤 연다. 제목: `release: dev → main (2026-12)`

**포함되는 주요 변경** (#38~#67)
- 가입·로그인: 카카오·구글·이메일 가입, 성별·생년월일(만 14세 미만 거절), 회원탈퇴(7일 유예·1년 보관)
- 첫 실행: 캐릭터 만나기 1번 톤 무대, 온보딩 말투, 스플래시·로딩 화면
- 홈: 햇빛 배경, 고양이 동작(하품·쓰다듬기), 글 대화 레퍼런스 톤·말풍선 꾹 누르기, 음성 마이크 막대
- 메뉴·설정: 전체 화면 설정(이름 바꾸기 팝업), 페이지 전환 통일, 뒤로 버튼 통일
- 리포트: 주 단위 표정·머릿속 방울·편지(준비 중 예시)
- 이용 한도: 글 무제한(분당 보호만), 음성 5분/회·10분/일·30분/월·동시 1통화·서버 종료
- 데이터: 대화 원문·기억 암호화 저장, 서버 에러 기록, PostHog 분석
- 저장소: 룰셋·dev 자동 머지

**운영 DB·환경**: [docs/PROD_RELEASE.md](docs/PROD_RELEASE.md) 1~5번 완료 기록을 여기에 적는다(적용한 마이그레이션 목록, 건너뛴 0019·0022, 음성 설정, 넣은 변수 이름).

**확인**: 진행 순서 8번 운영 확인 항목 체크리스트.

🤖 Generated with [Claude Code](https://claude.com/claude-code)


## 2026-12-02 운영 DB 적용 기록

- 적용 전 백업: 운영에 백업·PITR이 없어 `public` 테이블 전체(`members` 3행, `invite_codes` 3행)와 함수 5개 정의·권한·정책을 읽기 전용으로 받아 로컬(`~/here-prod-backup-2026-12-02.json`, 저장소 밖, 본인만 읽기)에 남겼다.
- 적용: 관리 API(here-prod만 닿는 프로젝트 토큰, here-dev는 403)로 38개 파일을 이름순으로 하나씩 실행했고, `0033` 앞에 0019의 pg_net 준비 부분(확장 생성·`revoke` 네 줄)만 따로 실행했다. 39단계 모두 성공, 마지막에 PostgREST 스키마 다시 읽기를 요청했다.
- 확인: 점검 SQL에서 `0019`·`0022`만 false. 확장 `pg_cron`·`pg_net`·`pgcrypto`·`supabase_vault`·`vector`. 회원 3명·초대코드 3개 그대로, 기존 회원 `basics_required` 0명. 크론 6개: `here-conversation-retention`·`here-activity-retention`·`here-withdrawn-purge`·`here-withdrawal-finalize`·`here-voice-watch`·`here-app-errors-retention`. `anon`의 `redeem_invite` 실행 권한 없음(초대 가입 막힘). 개발 주소로 보내는 `dispatch_conversation_work`는 만들지 않았다. 음성 설정(`voice_watch_config` 꺼짐, `voice_control_authority` 비어 있음)은 아직이다.
- **남은 점검 — pg_net 권한**: 0019의 `revoke`를 실행했는데도 `anon`·`authenticated`가 `net.http_post` 실행·`net` 스키마 사용 권한을 그대로 갖고 있다. 확장을 설치한 Supabase 관리자 역할이 준 권한이라 `postgres` 역할의 `revoke`로 지워지지 않은 것으로 보인다. `net` 스키마가 REST API에 노출돼 있지 않으면 브라우저에서 부를 수 없지만, 노출 스키마 설정은 이번 토큰으로 확인하지 못했다(대시보드 → Settings → API → Exposed schemas에서 `net`이 없는지 확인). here-dev도 같은 상태인지 확인이 필요하다.
- 동의 버전 이름이 `2026-11-28-dev-v3`로 들어갔다. 운영은 기억이 꺼져 있어 화면에 나오지 않는다.

## 2026-12-02 병합 뒤 운영 마무리 기록

- main 병합(PR #68, `f4aa080`) → Vercel Production 배포 Ready, `here-prod.vercel.app`에 연결됨. 첫 화면 정상, 로그인 전 API는 401, 옛 `/api/realtime`은 405.
- **카카오 로그인**: 처음엔 운영 Supabase 콜백에서 모두 실패했다. 원인 둘을 고쳤다. ① 카카오 앱이 이메일을 주지 않는데 운영은 이메일 필수였다 → `external_kakao_email_optional = true`(관리 API, 사용자 승인). ② `Unable to exchange external code` → 운영 Supabase의 카카오 Client Secret이 앱 값과 달랐다 → 사용자가 기존 값을 복사해 다시 넣음. 카카오 앱 "Here Dev"의 리디렉트 URI에 운영 Supabase 콜백을 추가했다(dev 것과 함께). 리디렉트 허용 목록에 `https://here-prod.vercel.app/**`. 로그인 → 캐릭터 만나기 첫 장면까지 확인.
- 운영 로그인 뒤 콘솔의 404(`/api/activity`, `/api/conversations`)는 기억 기능이 꺼진 운영에서 의도된 응답이다.
- **음성**: `voice_control_authority.token_hash`(운영 `VOICE_CONTROL_SECRET`의 sha256, 일치 확인), `voice_watch_config`(endpoint here-prod, enabled, 우회 없음)를 넣었다. 실제 통화 1회: 시작 확인 후 8초 집계, 기한 구간 5분, 종료·감시 작업 정상(`closed`), `here-voice-watch` 크론 성공. 그 앞의 준비 단계에서 끝난 시도 1건은 `cancelled`·시작 미확인이라 차감되지 않았다. 5분 자동 종료는 운영에서 따로 해 보지 않았다(dev에서 검증).
- 남은 것: 구글 로그인 확인, Exposed schemas에 `net` 없는지 확인, 비밀번호 최소 길이(6자), 카카오 앱 이름 "Here Dev", 비밀값·백업 파일과 Supabase 토큰 정리, 이 문서 dev 커밋.

## 2026-12-02 운영 기억 기능 켜기 (사용자 결정, 팀·법무 확인 전)

- 코드: `memoryEnabled`가 운영이면 무조건 끄던 조건을 없애고, here-dev·here-prod DB에서 `MEMORY_ENABLED=true`일 때만 켠다. 웹 검색은 운영에서 계속 막는다.
- DB: `0041_memory_worker_endpoint.sql` — 0019·0022의 고정 주소 대신 `memory_worker_config.base_url`을 읽는다. dev는 기존 here-dev 주소로 자동 설정되고, 운영은 비어 있다가 켤 때 `https://here-prod.vercel.app`을 넣는다. 비어 있으면 작업을 보내지 않는다. 크론 두 개(`here-conversation-worker`, `here-context-maintenance`)도 함께 등록한다.
- 켜는 순서: ① 이 PR이 dev → main으로 운영 배포 ② 운영 DB에 0041 적용 + `base_url` 설정 ③ Vercel Production에 `MEMORY_ENABLED=true` 추가 후 재배포 ④ 운영에서 동의 → 글 대화 → 기억 저장·회상 확인. here-dev에도 0041을 적용해야 한다(이번 토큰으로는 dev에 접근할 수 없음).
- 주의: 동의 문구(`2026-11-28-dev-v3`)와 개인정보 처리방침이 초안인 채로 실제 사람의 대화 요약을 저장하게 된다.
- 2026-12-03: 운영 DB에 0041 적용함. `memory_worker_config.base_url`은 비워 둠(작업을 보내지 않음), 크론 `here-conversation-worker`·`here-context-maintenance` 등록됨. `base_url`과 `MEMORY_ENABLED`는 이 코드가 main에 배포된 뒤 넣는다.
