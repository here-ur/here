# 구조와 계층

## 폴더

```
src/main/java/ur/here/
  <도메인>/              member · voice · chat · memory · report · onboarding · cat · home · help
                        (프론트 src/features/<기능>과 같은 이름)
    controller/         컨트롤러(요청·응답)
      port/             서비스 인터페이스 (VoiceWatchService)
      request/          컨트롤러만 쓰는 요청 본문 `…Request` (서비스가 받는 값으로 바꿔서 넘긴다)
      response/         HTTP 응답 JSON 전용 `…Response` (컨트롤러가 서비스 결과를 바꿔 만든다)
    service/            서비스 구현 (VoiceWatchServiceImpl) + 서비스 안의 흐름 (VoiceWatcher)
      <역할>/           역할이 셋 이상 섞이고 파일이 많을 때만 (아래 "역할 폴더")
      port/             서비스가 쓰는 바깥 연결 인터페이스: 저장소, 외부 API (VoiceCallRepository, LiveSessionObserver)
    scheduler/          시간으로 깨어나는 진입점 (VoiceWatchScheduler)
    domain/             엔티티, 값 객체 (VoiceCall, VoiceUsage)
      dto/              서비스가 받는 값 `…Request`, 돌려주는 값 `…Result` (CallCheckResult)
      enums/            상태 값 (VoiceCallState)
    infrastructure/     service/port 구현 (VoiceCallRepositoryImpl, OpenAiLiveSessionObserver)
      jpa/              Spring Data JPA 저장소
  common/               모든 도메인이 같이 쓰는 기반. 계층이 아니라 기능별로 묶는다(아래)
    security/           로그인 토큰 검증, 회원·탈퇴 확인, AuthenticatedMember
    exception/          ErrorCode, BusinessException, GlobalExceptionHandler
    config/             Clock(DB와 같은 마이크로초 단위), 스케줄러 설정
    crypto/             대화 암호화: FieldCipher(포트), AesGcmFieldCipher(구현), EncryptedField, CryptoProperties
    ai/                 AI 호출: AiClient(포트), RunyourAiClient(구현), StructuredRequest, AiProperties
    http/               외부 API 응답 본문을 제한 시간 안에서 읽기: TimedBodyReader
    scheduling/         타이머: SerialScheduler(포트), ExecutorSerialSchedulerFactory(구현)
```

AI 지시문(요약·정리 등 백엔드용)은 코드 문자열이 아니라 `src/main/resources/prompts/*.md` 파일에 둔다. `PromptText.load`가 마크다운처럼 읽는다(줄바꿈 한 번은 이어 쓰기, 빈 줄은 문단 나눔). 지시문마다 버전 상수를 두고, 파일을 고치면 버전을 올리라고 테스트가 알려 준다(예: `ConversationSummaryWorkerTest`). 호야 캐릭터 대화 지시문의 원본은 저장소 루트의 `prompts/`(Next와 공용)이고, 서버는 `resources/prompts/companion/`의 복사본을 쓴다. 둘이 다르면 `CompanionPromptsTest`가 실패한다.

### 역할 폴더 (지금은 `chat`만)

`chat`은 글과 음성에서 **할 말을 만들고**, `voice`는 통화의 **시작·시간·종료를 관리한다**. 의존은 `chat → voice` 한 방향이다.

`chat`은 역할이 많아 `service`와 `domain`을 같은 이름으로 나눈다. 다른 도메인은 나누지 않는다.

| 역할 | 하는 일 | 부르는 역할 |
|---|---|---|
| `context` | 말 분석, 기억·맥락 모으기, 지시문 | 없음 |
| `search` | 웹 검색과 출처 | 없음 |
| `reply` | AI 답 받기와 저장 | `context`, `search` |
| `live` | 통화 시작 준비 | `context` |

- 진입점(`…ServiceImpl`)과 여러 역할이 같이 쓰는 것은 `service`·`domain` 바로 아래에 둔다.
- 역할 폴더 안에는 `dto`·`enums`를 따로 만들지 않는다.

`common`은 업무 도메인이 없는 기술 도구 모음이라 **기능별 폴더**에 포트·구현·설정·값을 함께 둔다(한 기능을 보려고 네 폴더를 오가지 않게). 구현 클래스는 package-private로 둬서 밖에서는 포트(인터페이스)만 보인다.

의존 방향: `controller(진입점) → controller/port(서비스 인터페이스) ← service → service/port ← infrastructure`, 그리고 모두 `domain`을 쓴다.
- `domain`은 다른 계층을 import하지 않는다(JPA 매핑 어노테이션만 예외).
- 컨트롤러·스케줄러는 서비스 **인터페이스**만 안다. 테스트에서 Fake 서비스로 바꿔 끼울 수 있다.
- 이름: 구현은 `…Impl`(서비스, 저장소), 외부 API 구현은 무엇에 붙는지 이름에 쓴다(`OpenAi…`).
- 도메인과 JPA 엔티티는 나누지 않는다(엔티티가 곧 도메인 모델, [ENTITY.md](ENTITY.md)).

## 로직을 어디에 둘까

| 규칙의 성격 | 둘 곳 | 예 |
|---|---|---|
| 자기 필드만 보고 판단하거나 바꿈 | 엔티티 메서드 | `VoiceCall.closeDue()`, `confirmStart()`, `Member.withdraw()` |
| 여러 엔티티를 모아 하는 계산 | 값 객체(일급 컬렉션) | `VoiceUsage.of(통화들, 한도, 지금).remainingSeconds()` |
| 트랜잭션·저장·외부 호출·순서 | 서비스(`service/`) | `VoiceWatchServiceImpl`, `VoiceWatcher` |

- 업무 규칙을 DB 함수(SQL)에 새로 만들지 않는다. `supabase/migrations`의 DB 함수에 있는 규칙은 Supabase 구조 때문에 거기 있던 것이라, 그 영역을 옮길 때 위 표대로 Java로 옮긴다.
- 시간은 `java.time.Clock`을 주입받는다(`Instant.now()` 직접 호출 금지).

## 새 도메인(또는 API)을 옮길 때 순서

1. `domain`: 엔티티·값 객체 ([ENTITY.md](ENTITY.md))
2. `service/port`: 저장소·외부 연결 인터페이스, `controller/port`: 서비스 인터페이스
3. `service`: 서비스 구현
4. `infrastructure`: JPA 저장소 + 포트 구현 ([DATABASE.md](DATABASE.md))
5. `controller`: 컨트롤러 ([API.md](API.md))
6. 테스트 ([TESTING.md](TESTING.md))

참고 구현: `voice/`(음성 감시)가 이 구조를 모두 갖춘 예다.
