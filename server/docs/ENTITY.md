# 엔티티 설계

참고 구현: `voice/domain/VoiceCall.java`, `member/domain/Member.java`

`domain/` 바로 아래에는 엔티티와 값 객체가 함께 있다. `@Entity`가 붙은 클래스가 엔티티(테이블 하나)이고, 나머지는 값 객체다. 이름에 `Entity`를 붙이지 않는다(도메인과 엔티티를 나누지 않으므로).

## 엔티티

```java
@Entity
@Table(name = "voice_usage_sessions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class VoiceCall {
    @Id private UUID id;
    ...
    public boolean closeDue(Instant now, boolean memberActive) { ... }  // 판단
    public void requestClose(Instant now) { ... }                     // 상태 변경
}
```

- 생성: 정적 팩토리(`Member.of(...)`, `VoiceWatch.start(...)`). 기본 생성자는 `PROTECTED`(JPA 전용).
- 상태 변경은 **이름 있는 메서드로만**(`withdraw()`, `requestClose()`). setter 없음.
- 엔티티 메서드에는 **자기 상태를 지키는 규칙**만. 여러 엔티티가 필요하면 도메인 서비스로([ARCHITECTURE.md](ARCHITECTURE.md)).
- 같은 요청이 두 번 와도 결과가 같게 만든다(예: `closeObserved`는 이미 닫혔으면 그대로).
- `equals`·`hashCode`: 만들지 않는다. 다른 트랜잭션의 엔티티끼리 비교하거나 `Set`에 넣을 때만 ID로 만든다.
- `@ToString` 두지 않는다(로그에 개인정보가 섞이고, 연관관계가 생기면 추가 조회·무한 호출).
- 연관관계(`@ManyToOne` 등)는 꼭 필요할 때만. 기본은 **ID로 참조**(`private UUID userId`). N+1 방지.
- **테이블의 모든 열을 매핑**한다(엔티티만 보고 테이블 구조를 알 수 있게). 단, **암호화된 열·jsonb 열**처럼 변환이 필요한 열은 그 열을 쓰는 API를 옮길 때 변환기와 함께 매핑하고, 클래스 주석에 빠진 열을 적는다(예: `ConversationMessage`의 `content`).
- DB의 문자열 상태 값은 enum + `AttributeConverter`(`VoiceCallState.DbConverter`, `Gender`, `MessageRole`).
- 회원 ID는 UUID(로그인 계정 ID와 같음). 회원과 관계없는 새 테이블만 Long ID를 써도 된다.

## 값 객체·그 밖의 클래스

- `record`는 쓰지 않는다.
- `final` 필드 + private 생성자 + 정적 팩토리. Lombok은 `@Getter`·`@EqualsAndHashCode`·`@ToString`·`@RequiredArgsConstructor(access = PRIVATE)`만(`@Setter`·`@Data` 금지). 회원 ID를 담은 객체는 `@ToString` 없이.

## 엔티티 사이 관계

- `@ManyToOne` 같은 관계는 **생명주기가 완전히 같을 때만**(함께 만들어지고 함께 지워지는 부모·자식, 예: 대화와 메시지) 쓴다. `fetch = LAZY`, 양방향(`@OneToMany`)은 꼭 필요할 때만.
- 그 밖에는 **ID로만** 가리킨다(예: `VoiceCall.userId`, `VoiceWatch.callId`). DB 외래키는 그대로 두어 무결성은 DB가 지킨다.
- 다른 테이블의 값이 같이 필요하면(목록에 작성자 이름 등) 관계 대신 조회 쿼리에서 join해 DTO로 가져온다.
- "회원의 ○○"는 `Member`에 `@OneToMany`를 두지 않고, 회원 ID로 ○○ 테이블을 조회한다.

## 보관 기간은 상수로

대화 원문 30일, 활동 365일, 탈퇴 유예 7일·보관 1년 같은 **보관 기간은 엔티티의 상수**로 둔다(예: `ConversationMessage.KEEP_FOR`, `Member.WITHDRAWAL_GRACE`).
개인정보 처리방침과 같아야 하는 정책 값이라, 관리 화면에서 바꾸지 못하게 하고 바꿀 때는 코드 리뷰를 거친다. 기준 시각 계산도 같은 엔티티의 정적 메서드에 둔다.

## 운영 값은 테이블로

한도·주기처럼 운영하며 바꿀 수 있는 값은 코드나 SQL 함수에 숫자로 박지 않고 설정 테이블에 둔다(관리 화면에서 바꾸면 다음 요청부터 적용).
요금·안전과 직결되면 열마다 이름을 붙이고 DB 제약으로 잘못된 값을 막는다. 앱은 읽기만 한다(`@Immutable`). 예: `voice/domain/VoiceUsageLimits.java` + `V2__voice_usage_limits.sql`.

## 테이블이 예전 구조에 맞춰져 있으면

Supabase 시절 테이블을 그대로 매핑하다 보면 쓰지 않는 열을 억지로 채우게 된다(예: `VoiceWatch`의 `token_hash`·`run_until`).
이럴 때 도메인과 엔티티를 따로 나누지 않고, **테이블을 고친다**(Flyway 마이그레이션). 단, 이관 중에는 예전 테이블을 그대로 두고 이관이 끝난 뒤 정리한다.
