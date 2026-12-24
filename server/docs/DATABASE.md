# DB

참고 구현: `voice/service/VoiceWatchServiceImpl.java`(트랜잭션), `voice/infrastructure/`, `db/migration/V1__app_account.sql`(앱 계정 권한)

## 연결과 권한

- Postgres에 직접 붙는다(Supabase REST 아님). 앱 계정 `here_api` 하나로 붙고, 테이블 **읽기·쓰기만** 할 수 있다(테이블 구조 변경 불가). 새 테이블도 자동으로 권한이 붙는다(V1).
- **누구의 데이터인지는 Java가 확인한다.** 회원 데이터는 항상 로그인한 회원 ID로 조회한다(`where user_id = 로그인한 회원`). API마다 "다른 회원 데이터에 접근하면 막힌다" 테스트를 둔다.
- 옛 Supabase의 RLS 규칙은 남아 있지만 앱 계정은 거치지 않는다(`bypassrls`). 새 테이블에 RLS 규칙을 만들지 않는다.
- 관리자 계정(postgres)은 앱에 두지 않는다(마이그레이션 단계에서만 씀).

## 트랜잭션

- 서비스 메서드에 `@Transactional`. 조회만 하는 메서드는 `@Transactional(readOnly = true)`(변경 감지·플러시를 건너뛰어 가볍다).
- 시간 제한이 필요한 조회는 쿼리 힌트(`jakarta.persistence.query.timeout`)로. 예: `member/infrastructure/jpa/MemberJpaRepository.java`
- 앱 계정 전체에 15초 쿼리 제한이 걸려 있다(DB 계정 설정).
- 서버는 켜질 때 DB에 붙지 않는다(DB 장애 때도 뜨고 헬스 체크 readiness로 알린다).

## 조회

- 테이블은 Spring Data JPA(`infrastructure/jpa/*JpaRepository`). 서비스는 포트(`service/port/*Repository`)만 안다.
- 쿼리는 모두 `infrastructure/jpa/*JpaRepository`에 둔다(네이티브 쿼리도 `@Query(nativeQuery = true)`). 포트 구현(`…RepositoryImpl`)에서 `EntityManager`로 쿼리를 만들지 않는다.
- 저장소 포트의 메서드 이름도 Spring Data 규칙을 따른다: `find…`, `exists…`, `save`. 잠그는 조회는 `…WithLock`(예: `findCallWithLockById`). `lockCall`처럼 따로 짓지 않는다.
- 동시에 같은 행을 고칠 수 있으면 잠근다: `@Lock(PESSIMISTIC_WRITE)` 또는 `select … for update skip locked`(여러 작업자가 나눠 가질 때).
- 회원 단위 락(`lockMember`)을 이미 잡았으면 그 안에서 행을 또 잠그지 않는다. 읽기만 할 때도 잠그지 않는다.
- SQL이 꼭 필요한 곳(pgvector 기억 검색, `skip locked`)만 네이티브 쿼리. 업무 규칙은 SQL에 넣지 않는다.
- N+1 주의: 목록을 돌며 연관 엔티티를 하나씩 읽지 않는다.

## DB 구조 바꾸기 (팀원 포함)

1. here-dev DB 관리 화면의 SQL 편집기에서 자유롭게 시험한다.
2. 확정한 SQL을 `src/main/resources/db/migration/V{다음 번호}__{설명}.sql`로 만들어 PR에 넣는다(설명은 영문 소문자·밑줄, 예: `V2__add_profile_table.sql`).
3. 머지되면 자동 배포가 Flyway로 적용한다. 문제가 있으면 배포가 멈추고 지금 버전이 그대로 돈다.

- 이미 적용된 파일은 고치지 않는다. 고칠 게 있으면 다음 번호 파일로.
- 열·테이블 삭제는 두 번에 나눈다: 먼저 코드에서 안 쓰게 배포 → 다음 파일에서 삭제.
- 운영 DB에는 SQL을 직접 실행하지 않는다.
- `supabase/migrations`는 이관이 끝날 때까지 예전 환경(Supabase)용으로 그대로 둔다.
