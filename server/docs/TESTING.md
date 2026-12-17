# 테스트

참고 구현: `voice/service/VoiceWatcherTest.java`(Fake), `voice/infrastructure/VoiceWatchDbTest.java`(실제 Postgres)

- Mock 대신 **Fake**(포트의 인메모리 구현)를 쓴다. Fake는 테스트의 `<도메인>/fake/`에(예: `voice/fake/InMemoryVoiceCallRepository`), 여러 도메인이 쓰는 것(`FakeClock`, `FakeSerialScheduler`)은 `common/fake/`에.
- 테스트 이름은 한국어 문장, `// given / when / then`, AssertJ. 테스트 하나는 동작 하나.
- 시간은 `FakeClock`, 타이머는 `FakeSerialScheduler`로 직접 넘긴다.
- DB 동작(RLS, 잠금, 제약, 마이그레이션)은 임베디드 Postgres(Docker 불필요)에 `src/test/resources/db/test-schema.sql` + Flyway 마이그레이션을 적용해 확인한다.
- 실행: `./gradlew test` (JDK 21)
