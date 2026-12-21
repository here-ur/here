# here 백엔드 (Spring)

Next의 `src/app/api`를 옮겨 오는 Spring Boot 서버다. 맥 미니의 이관 환경에서 돌고, 이관이 끝나면 화면(Vercel)이 이 서버를 부른다.

## 작업 전에 읽을 문서

| 작업 | 문서 |
|---|---|
| 어디에 무엇을 만들지 (폴더, 계층, 로직 위치) | [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) |
| 엔티티·값 객체 만들기 | [docs/ENTITY.md](docs/ENTITY.md) |
| DB 조회·권한, **DB 구조 바꾸기** | [docs/DATABASE.md](docs/DATABASE.md) |
| API 옮기기, 로그인, 실패 응답, 로그 | [docs/API.md](docs/API.md) |
| 테스트 | [docs/TESTING.md](docs/TESTING.md) |
| 설정·비밀값·배포 | [docs/CONFIG.md](docs/CONFIG.md) |

## 꼭 지킬 것

- API 계약(경로·JSON·상태 코드·오류 문구)은 Next와 똑같이. 화면 코드는 고치지 않는다.
- 업무 규칙은 Java에(DB 함수에 새로 만들지 않는다). 시간은 `Clock` 주입.
- 트랜잭션은 서비스의 `@Transactional`(조회만 하면 `readOnly = true`). 회원 데이터는 Java에서 본인 것인지 확인하고, API마다 다른 회원 접근 차단 테스트를 둔다.
- 실패는 `BusinessException(ErrorCode.X)`. 비밀값·개인정보를 코드·로그·응답에 남기지 않는다.
- 로그는 `[작업 이름] 한국어 내용 key=값` 형식(예: `[대화 요약] 실패 cause=AI_UNAVAILABLE`). 자세한 건 [docs/API.md](docs/API.md).
- DB 구조는 `db/migration`의 새 파일로만 바꾼다(이미 적용된 파일은 고치지 않음).
- `record`·setter·`@Data` 금지, 주석은 한국어, 테스트는 Fake + 한국어 이름.
- 주입받는 필드 이름은 타입 이름 그대로(`VoiceCallRepository voiceCallRepository`). `calls`처럼 줄이지 않는다.
- 주입만 하는 생성자는 직접 쓰지 않고 `@RequiredArgsConstructor`. 생성자에서 값을 검사·가공하거나 `@Value`를 받을 때만 직접 쓴다.
- 메서드 호출을 인자 안에 겹쳐 넣지 않는다. 중간 값은 이름 있는 변수로 빼서 넘긴다(줄이 늘어도 괜찮음).

## 명령어

```bash
cd server
./gradlew test       # 테스트 (JDK 21)
./gradlew bootRun    # 로컬 실행
```
