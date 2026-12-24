package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ur.here.common.fake.FakeClock;
import ur.here.common.security.FakeAuthServer;
import ur.here.common.security.TestTokens;

/**
 * 앱처럼 HTTP로 API를 부르는 테스트의 공통 준비: 실제 Postgres, 로그인 토큰, 멈춘 시계.
 * DB는 하위 테스트들이 같이 쓰고 JVM이 끝날 때 꺼진다. 서버 시각은 늘 NOW다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "here.voice-watch.enabled=false")
@Import(ApiDbTest.FixedClock.class)
abstract class ApiDbTest {

    /** 한국 시각 2026-12-16 12:00 */
    protected static final Instant NOW = Instant.parse("2026-12-16T03:00:00Z");
    protected static final String CONSENT_VERSION = "test-v2";
    /** 기억만 포함하고 대화 저장은 포함하지 않는 예전 동의 */
    protected static final String OLD_CONSENT_VERSION = "test-v1";

    protected static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final EmbeddedPostgres POSTGRES = start();
    protected static final JdbcClient ADMIN = JdbcClient.create(POSTGRES.getPostgresDatabase());
    private static final FakeAuthServer AUTH = FakeAuthServer.start();
    private static final String ISSUER = AUTH.baseUrl() + "/auth/v1";
    private static final TestTokens TOKENS = TestTokens.issuedBy(ISSUER);

    static {
        AUTH.serve(TOKENS.publicJwks());
        try {
            ADMIN.sql(new ClassPathResource("db/test-schema.sql").getContentAsString(StandardCharsets.UTF_8)).update();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Flyway.configure()
                .dataSource(POSTGRES.getPostgresDatabase())
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .load()
                .migrate();
        ADMIN.sql("""
                insert into public.consent_versions (version, covers_memory, covers_conversation, is_current)
                values (:old, true, false, false), (:current, true, true, true)""")
                .param("old", OLD_CONSENT_VERSION).param("current", CONSENT_VERSION).update();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("HERE_DB_URL", () -> "jdbc:postgresql://localhost:" + POSTGRES.getPort() + "/postgres");
        registry.add("HERE_DB_USER", () -> "here_api");
        registry.add("spring.datasource.password", () -> "test");
        registry.add("HERE_AUTH_ISSUER", () -> ISSUER);
    }

    private static EmbeddedPostgres start() {
        try {
            return EmbeddedPostgres.builder().start();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @TestConfiguration
    static class FixedClock {

        @Bean
        @Primary
        Clock fixedClock() {
            return new FakeClock(NOW);
        }
    }

    @Autowired
    private Environment environment;

    private final HttpClient httpClient = HttpClient.newHttpClient();
    protected final UUID userId = newUserId();
    protected final UUID otherUserId = UUID.randomUUID();

    /** 회원마다 결과가 다른 기능은 조건에 맞는 회원 ID로 바꿔 쓴다 */
    protected UUID newUserId() {
        return UUID.randomUUID();
    }

    @BeforeEach
    void insertMembers() {
        ADMIN.sql("delete from auth.users").update();
        insertMember(userId);
        insertMember(otherUserId);
    }

    /** 회원(userId)으로 로그인해 부른다 */
    protected HttpResponse<String> get(String path) {
        HttpRequest request = requestTo(path).header("Authorization", "Bearer " + TOKENS.validFor(userId)).build();
        return send(request);
    }

    /** 회원(userId)으로 로그인해 JSON을 보낸다 */
    protected HttpResponse<String> post(String path, String json) {
        return postAs(path, json, "application/json");
    }

    protected HttpResponse<String> postAs(String path, String body, String contentType) {
        HttpRequest request = requestTo(path)
                .header("Authorization", "Bearer " + TOKENS.validFor(userId))
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return send(request);
    }

    /** 회원(userId)으로 로그인해 헤더 하나를 더 붙여 JSON을 보낸다 */
    protected HttpResponse<String> postWithHeader(String path, String json, String name, String value) {
        HttpRequest request = requestTo(path)
                .header("Authorization", "Bearer " + TOKENS.validFor(userId))
                .header("Content-Type", "application/json")
                .header(name, value)
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        return send(request);
    }

    /** 회원(userId)으로 로그인해 지운다 */
    protected HttpResponse<String> delete(String path) {
        HttpRequest request = requestTo(path)
                .header("Authorization", "Bearer " + TOKENS.validFor(userId))
                .DELETE()
                .build();
        return send(request);
    }

    /** 회원(userId)으로 로그인해 JSON으로 바꾼다 */
    protected HttpResponse<String> put(String path, String json) {
        return putAs(userId, path, json);
    }

    protected HttpResponse<String> putAs(UUID owner, String path, String json) {
        HttpRequest request = requestTo(path)
                .header("Authorization", "Bearer " + TOKENS.validFor(owner))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(json))
                .build();
        return send(request);
    }

    protected HttpResponse<String> deleteWithoutLogin(String path) {
        return send(requestTo(path).DELETE().build());
    }

    protected HttpResponse<String> postWithoutLogin(String path, String json) {
        HttpRequest request = requestTo(path)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        return send(request);
    }

    /** 키 순서는 보지 않고 내용이 같은지 비교한다. 빠진 값과 null은 다르게 본다 */
    protected void assertBody(HttpResponse<String> response, String expectedJson) {
        JsonNode actual = JSON_MAPPER.readTree(response.body());
        JsonNode expected = JSON_MAPPER.readTree(expectedJson);
        assertThat(actual).isEqualTo(expected);
    }

    protected HttpResponse<String> getWithoutLogin(String path) {
        return send(requestTo(path).build());
    }

    /** DB 조회가 실패하는 상황: 표 이름을 잠깐 바꿔 둔 채로 부른다 */
    protected HttpResponse<String> getWhileTableIsMissing(String table, String path) {
        ADMIN.sql("alter table public." + table + " rename to missing_table").update();
        try {
            return get(path);
        } finally {
            ADMIN.sql("alter table public.missing_table rename to " + table).update();
        }
    }

    /** DB에 저장하지 못하는 상황: 표 이름을 잠깐 바꿔 둔 채로 보낸다 */
    protected HttpResponse<String> postWhileTableIsMissing(String table, String path, String json) {
        ADMIN.sql("alter table public." + table + " rename to missing_table").update();
        try {
            return post(path, json);
        } finally {
            ADMIN.sql("alter table public.missing_table rename to " + table).update();
        }
    }

    protected HttpResponse<String> postWhileTableIsMissing(String table, String path, String json, String name, String value) {
        ADMIN.sql("alter table public." + table + " rename to missing_table").update();
        try {
            return postWithHeader(path, json, name, value);
        } finally {
            ADMIN.sql("alter table public.missing_table rename to " + table).update();
        }
    }

    protected HttpResponse<String> deleteWhileTableIsMissing(String table, String path) {
        ADMIN.sql("alter table public." + table + " rename to missing_table").update();
        try {
            return delete(path);
        } finally {
            ADMIN.sql("alter table public.missing_table rename to " + table).update();
        }
    }

    private HttpRequest.Builder requestTo(String path) {
        String port = environment.getProperty("local.server.port");
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    private HttpResponse<String> send(HttpRequest request) {
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private void insertMember(UUID id) {
        ADMIN.sql("insert into public.members (user_id) values (:u)").param("u", id).update();
    }

    /** 이야기 중인 통화 */
    protected UUID insertActiveCall(UUID owner, Instant startedAt, Instant deadlineAt) {
        return insertCall(owner, "active", startedAt, deadlineAt, null);
    }

    protected void insertEndedCall(UUID owner, Instant startedAt, int seconds) {
        Instant endedAt = startedAt.plusSeconds(seconds);
        insertCall(owner, "closed", startedAt, endedAt, endedAt);
    }

    protected UUID insertCall(UUID owner, String state, Instant startedAt, Instant deadlineAt, Instant endedAt) {
        UUID id = UUID.randomUUID();
        Timestamp ended = endedAt == null ? null : Timestamp.from(endedAt);
        ADMIN.sql("""
                insert into public.voice_usage_sessions
                  (id, user_id, token_hash, state, reserved_at, reservation_expires_at, provider_session_id, started_at, deadline_at, ended_at)
                values (:id, :u, repeat('a', 64), :state, :started, :started, 'sess_test', :started, :deadline, :ended)""")
                .param("id", id).param("u", owner).param("state", state)
                .param("started", Timestamp.from(startedAt)).param("deadline", Timestamp.from(deadlineAt)).param("ended", ended)
                .update();
        return id;
    }

    /** 예약만 되고 생성 전인 통화(Next가 만든 행) */
    protected UUID insertReservedCall(UUID owner, Instant expiresAt) {
        UUID id = UUID.randomUUID();
        ADMIN.sql("""
                insert into public.voice_usage_sessions
                  (id, user_id, token_hash, state, reserved_at, reservation_expires_at, metering_start_confirmed)
                values (:id, :u, repeat('a', 64), 'reserved', :now, :expires, false)""")
                .param("id", id).param("u", owner)
                .param("now", Timestamp.from(NOW)).param("expires", Timestamp.from(expiresAt))
                .update();
        return id;
    }
}
