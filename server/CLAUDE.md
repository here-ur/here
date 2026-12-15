# here 백엔드 (Spring)

`src/app/api`의 Next API를 하나씩 옮겨 오는 Spring Boot 서버다. 화면(Next)은 Vercel에 그대로 있고, 옮긴 API만 Vercel이 이 서버로 넘긴다. 아직 옮긴 API는 없다.

버전은 [docs/STACK_VERSIONS.md](../docs/STACK_VERSIONS.md)를 따른다.

## 명령어

```bash
cd server
./gradlew test       # 테스트 (JDK 21 필요)
./gradlew bootRun    # 로컬 실행 (8080)
./gradlew bootJar    # 실행 jar
```

## 폴더

```
src/main/java/ur/here/
  <도메인>/              member · voice · chat · memory · report · onboarding · cat · home · help
                        (프론트의 src/features/<기능>과 같은 이름)
    domain/             엔티티·도메인 모델·포트(Repository 인터페이스). JPA 매핑 어노테이션 외에 Spring·JDBC·HTTP를 모른다
    application/        서비스(유스케이스)
    presentation/       컨트롤러
    infrastructure/     포트 구현: Spring Data JPA 저장소 + 어댑터(회원 권한·예외 변환), 외부 API
  global/               모든 도메인이 같이 쓰는 기술 기반
    security/           로그인 토큰 검증, 회원·탈퇴 확인, AuthenticatedMember
    db/                 MemberScope (회원 권한으로 DB 부르기)
    error/              ErrorCode, BusinessException, GlobalExceptionHandler (모든 실패 응답)
```

의존 방향: presentation → application → domain ← infrastructure. domain은 다른 계층을 import하지 않는다. 테스트는 같은 패키지 경로에 두고, Fake(인메모리 포트 구현)는 해당 도메인의 테스트 `domain` 패키지에 둔다(예: `member/domain/InMemoryMemberRepository`).
`record`는 쓰지 않는다. 엔티티는 `@NoArgsConstructor(access = PROTECTED)` + 정적 팩토리 + 이름 있는 행동 메서드(예: `withdraw()`), `equals`·`hashCode`는 다른 트랜잭션의 엔티티끼리 비교하거나 `Set`에 넣을 때만 만들고, 만들면 ID로만 비교한다. 엔티티 사이 연관관계(지연 로딩)는 꼭 필요할 때만 두고 ID로 참조한다(N+1 방지). 그 밖의 클래스는 `final` 필드 + private 생성자 + 정적 팩토리 메서드로 만들고, Lombok은 `@Getter`·`@EqualsAndHashCode`·`@ToString`·`@RequiredArgsConstructor(access = PRIVATE)`만 쓴다(`@Setter`·`@Data` 금지). 상태가 바뀌는 도메인 객체는 바꾸는 메서드에 이름을 붙인다.

## 로그인

- 모든 경로는 기본으로 로그인이 필요하다. 열려 있는 것은 `/actuator/health`뿐이고, `/api/internal/**`(크론 작업)는 작업 토큰 확인을 만들 때까지 막혀 있다.
- 로그인한 회원이 필요한 컨트롤러는 매개변수로 `AuthenticatedMember`를 받는다. 토큰 검증(ES256 고정, 발급자·대상·만료)과 회원·탈퇴 확인은 이미 끝난 상태다.
- 토큰 발급자는 설정값(`HERE_AUTH_ISSUER`)이다. 지금은 Supabase Auth이고, 로그인을 Spring으로 옮기면 이 값만 바꾼다. 코드에는 Supabase 전용 코드를 두지 않는다.

## DB

- Supabase REST가 아니라 Postgres에 직접 붙는다. 계정 `here_api`는 스스로는 권한이 없다.
- 테이블은 **Spring Data JPA**로, 기존 DB 함수·기억 검색(pgvector)은 네이티브 쿼리로 부른다. 스키마는 SQL 마이그레이션으로만 바꾼다(`ddl-auto: none`).
- 회원 데이터는 반드시 `global/db/MemberScope.asMember(회원 ID, 시간 제한, ...)` 안에서 읽고 쓴다. 트랜잭션 안에서만 `authenticated` 역할과 회원 ID가 걸려서 RLS 규칙과 `auth.uid()`가 적용된다. 그 밖에서 JPA로 회원 테이블을 읽으면 `permission denied`다.
- 서버는 켜질 때 DB에 붙지 않는다(DB 장애 때도 뜨고 헬스 체크 readiness로 알린다).
- 기억 검색(pgvector)도 DB 함수(`match_memories` 등)를 같은 방식(MemberScope 안, 네이티브 쿼리)으로 부른다.

## 설정

| 이름 | 내용 |
|---|---|
| `HERE_AUTH_ISSUER` | 로그인 토큰 발급자 주소 (공개 키는 그 아래 `/.well-known/jwks.json`) |
| `HERE_DB_URL` | Postgres JDBC 주소 |
| `HERE_DB_USER` | DB 계정 (기본 `here_api`) |
| `spring.datasource.password` | DB 비밀번호. **비밀값 파일로만** 받는다 |

비밀값은 `/run/secrets/` 아래 파일(파일 이름 = 설정 이름)로 들어온다. 로컬에서는 `HERE_SECRETS_DIR`로 다른 폴더를 가리킨다.

## 옮길 때 지킬 것

- **API 계약은 그대로.** 경로, 요청·응답 JSON, 상태 코드, 오류 문구를 Next 쪽과 똑같이 맞춘다. 화면 코드는 고치지 않는다.
- 실패는 `throw new BusinessException(ErrorCode.X)` 하나로 던진다. 도메인별 예외 클래스를 만들지 않는다. 새 실패는 `ErrorCode`에 상태 코드·문구를 추가한다.
- 응답은 `GlobalExceptionHandler`만 만든다(`{"error": "..."}`). 보안 필터의 실패도 `HandlerExceptionResolver`로 넘겨 같은 곳에서 응답한다. 스택·쿼리·내부 경로를 응답에 넣지 않는다.
- 모든 응답은 `Cache-Control: no-store`다.
- 관리자 DB 계정(postgres)과 service role 키를 이 서버에 두지 않는다. 회원 데이터는 회원 권한으로만 부른다.
- 비밀값은 코드·설정 파일·이미지에 넣지 않는다. 배포 때 파일로 주입된다.
- 위기 안내(109)와 "진단하지 않는다" 기준은 루트 [CLAUDE.md](../CLAUDE.md)와 같다.
- 한 API를 옮기는 PR에는 그 API의 Next 코드와 비교한 표를 남기고, 문서도 같이 고친다.

## 코드 규칙

- 주석은 한국어.
- setter를 쓰지 않는다. 생성은 정적 팩토리 메서드로(위 '폴더'의 클래스 규칙).
- 테스트는 Mock 대신 Port의 **Fake 구현**(인메모리)을 쓴다. 테스트 이름은 한국어, `// given / when / then`, AssertJ.
