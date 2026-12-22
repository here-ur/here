package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ur.here.common.ai.FakeAiServer;
import ur.here.common.crypto.EncryptedField;
import ur.here.common.crypto.TestCiphers;
import ur.here.memory.controller.port.MemoryOrganizeService;
import ur.here.memory.domain.MemoryOrganizePlan;
import ur.here.memory.domain.dto.EncryptedContent;
import ur.here.memory.domain.dto.MemoryOrganizeJobResult;
import ur.here.memory.domain.enums.SummaryTable;
import ur.here.memory.service.MemoryCipher;
import ur.here.memory.service.MemoryOrganizeWorker;

/**
 * 기억 정리(예전 DB 함수 + Next 작업자)를 실제 Postgres와 가짜 AI 서버로 확인한다.
 * 합치기·버리기·대화 요약 다시 쓰기, 대상 고르기(동의·진행 중·하루 실패), 그사이 바뀌면 버리기.
 * pgvector는 테스트 DB에 없어 글자 형식 벡터와 같은 이름의 거리 연산자로 흉내 낸다(test-schema.sql).
 */
@SpringBootTest(properties = "HERE_AUTH_ISSUER=http://127.0.0.1:1/auth/v1")
class MemoryOrganizeDbTest {

    private static final EmbeddedPostgres POSTGRES = start();
    private static final JdbcClient ADMIN = JdbcClient.create(POSTGRES.getPostgresDatabase());
    private static final FakeAiServer AI = FakeAiServer.start();
    private static final String CONSENT_VERSION = "test-v1";

    static {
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
        ADMIN.sql("insert into public.consent_versions (version, covers_memory, covers_conversation, is_current) values (:v, true, true, true)")
                .param("v", CONSENT_VERSION).update();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("HERE_DB_URL", () -> "jdbc:postgresql://localhost:" + POSTGRES.getPort() + "/postgres");
        registry.add("HERE_DB_USER", () -> "here_api");
        registry.add("spring.datasource.password", () -> "test");
        registry.add("here.ai.api-key", () -> "test-key");
        registry.add("here.ai.base-url", AI::baseUrl);
        registry.add("here.crypto.current-key-version", () -> "1");
        registry.add("here.crypto.keys.1", () -> TestCiphers.KEY_1);
        registry.add("here.crypto.hmac-key", () -> TestCiphers.HMAC_KEY);
    }

    @AfterAll
    static void stop() throws IOException {
        AI.close();
        POSTGRES.close();
    }

    private static EmbeddedPostgres start() {
        try {
            return EmbeddedPostgres.builder().start();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Autowired
    private MemoryOrganizeWorker memoryOrganizeWorker;

    @Autowired
    private MemoryOrganizeService memoryOrganizeService;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final UUID userId = UUID.randomUUID();
    private MemoryCipher cipher;
    private int requestsBefore;

    @BeforeEach
    void setUp() {
        ADMIN.sql("delete from auth.users").update();
        insertMember(userId, null);
        insertConsent(userId);
        cipher = MemoryCipher.of(TestCiphers.vectorKeys(), userId);
        requestsBefore = AI.received().size();
    }

    @Test
    void 비슷한_기억_둘은_먼저_만든_기억에_합친_요약을_저장하고_나중_기억은_삭제_상태로_바꾼다() {
        // given: 같은 얘기를 담은 기억 둘(older가 먼저 만들어짐)
        UUID older = insertMemory("사용자는 산책을 좋아한다", minutesAgo(60), vector(1, 0, 0), null);
        UUID newer = insertMemory("사용자는 공원 산책을 즐긴다", minutesAgo(30), vector(0.9, 0.1, 0), null);
        replyPlan(Map.of("chat_summary", "", "groups", List.of(Map.of("ids", List.of(older.toString(), newer.toString()),
                "summary", "사용자는 공원 산책을 좋아한다")), "discard", List.of()));
        replyEmbedding();

        // when
        memoryOrganizeWorker.run();

        // then: older에 합친 요약(암호화)·임베딩, newer는 삭제 상태, 합친 이력
        Map<String, Object> keptMemory = memoryRow(older);
        assertThat(keptMemory.get("status")).isEqualTo("ready");
        assertThat(decryptMemory(keptMemory)).isEqualTo("사용자는 공원 산책을 좋아한다");
        assertThat(keptMemory.get("prompt_version")).isEqualTo("context-merge-v1");
        Map<String, Object> mergedMemory = memoryRow(newer);
        assertThat(mergedMemory.get("status")).isEqualTo("deleted");
        assertThat(mergedMemory.get("summary")).isEqualTo("");
        assertThat(mergedMemory.get("embedding")).isNull();
        assertThat(ids("select source_id from public.memory_merge_sources where target_id = '" + older + "'")).containsExactly(newer);
    }

    @Test
    void AI가_인사뿐이라고_버린_기억은_삭제_상태로_바꾼다() {
        // given
        UUID greeting = insertMemory("사용자가 인사했다", minutesAgo(30), vector(1, 0, 0), null);
        replyPlan(Map.of("chat_summary", "", "groups", List.of(),
                "discard", List.of(Map.of("id", greeting.toString(), "reason", "no_new_information"))));

        // when
        memoryOrganizeWorker.run();

        // then
        assertThat(memoryRow(greeting).get("status")).isEqualTo("deleted");
    }

    @Test
    void 새_대화가_있으면_대화_요약을_다시_쓰고_어느_대화까지_반영했는지_남긴다() {
        // given: 대화 요약에 아직 반영 안 된 대화 묶음
        UUID batch = insertBatch();
        insertMessage(batch, "user", "요즘 이직 고민 중이야", minutesAgo(20));
        replyPlan(Map.of("chat_summary", "사용자가 이직을 고민하고 있다고 말했다", "groups", List.of(), "discard", List.of()));

        // when
        memoryOrganizeWorker.run();

        // then: 대화 요약(암호화, 버전 1)과 반영한 묶음
        Map<String, Object> state = ADMIN.sql("select * from public.chat_context_state where user_id = :u").param("u", userId).query().singleRow();
        String summary = cipher.decryptSummary(SummaryTable.CHAT_CONTEXT_STATE, (String) state.get("summary"),
                ((Number) state.get("summary_key_version")).intValue());
        assertThat(summary).isEqualTo("사용자가 이직을 고민하고 있다고 말했다");
        assertThat(state.get("revision")).isEqualTo(1L);
        assertThat(ids("select batch_id from public.chat_context_sources")).containsExactly(batch);
    }

    @Test
    void 암호화해_둔_기억과_대화는_풀어서_AI에_보낸다() {
        // given
        insertMemory("사용자는 산책을 좋아한다", minutesAgo(30), vector(1, 0, 0), null);
        UUID batch = insertBatch();
        insertMessage(batch, "user", "오늘 한강 갔어", minutesAgo(20));
        replyPlan(Map.of("chat_summary", "사용자가 한강에 갔다", "groups", List.of(), "discard", List.of()));

        // when
        memoryOrganizeWorker.run();

        // then
        JsonNode input = planInput();
        assertThat(input.path("nightly").asBoolean()).isTrue();
        assertThat(input.path("memories").get(0).path("summary").asString()).isEqualTo("사용자는 산책을 좋아한다");
        assertThat(input.path("messages").get(0).path("content").asString()).isEqualTo("오늘 한강 갔어");
    }

    @Test
    void 오늘_정리하지_않은_기억을_보낼_때_가장_비슷한_기억_두_개도_함께_AI에_보낸다() {
        // given: seed는 오늘 안 봄, 나머지 셋은 오늘 이미 봄. near·middle이 seed와 가깝고 far는 멂
        UUID seed = insertMemory("산책", minutesAgo(50), vector(1, 0, 0), null);
        UUID near = insertMemory("공원", minutesAgo(40), vector(0.9, 0.1, 0), Instant.now());
        UUID middle = insertMemory("걷기", minutesAgo(30), vector(0.6, 0.4, 0), Instant.now());
        UUID far = insertMemory("면접", minutesAgo(20), vector(0, 0, 1), Instant.now());
        replyPlan(Map.of("chat_summary", "", "groups", List.of(), "discard", List.of()));

        // when
        memoryOrganizeWorker.run();

        // then: seed + 가까운 둘, 먼 것은 빠짐
        List<String> shownIdList = new ArrayList<>();
        for (JsonNode memory : planInput().path("memories")) {
            shownIdList.add(memory.path("id").asString());
        }
        assertThat(shownIdList).containsExactlyInAnyOrder(seed.toString(), near.toString(), middle.toString()).doesNotContain(far.toString());
    }

    @Test
    void 오늘_기억을_다_정리한_회원은_오늘_다시_정리하지_않는다() {
        // given: 한 번 정리함
        insertMemory("사용자는 산책을 좋아한다", minutesAgo(30), vector(1, 0, 0), null);
        replyPlan(Map.of("chat_summary", "", "groups", List.of(), "discard", List.of()));
        memoryOrganizeWorker.run();

        // when
        List<UUID> dueMemberIdList = memoryOrganizeService.findDueMembers(10);

        // then
        assertThat(dueMemberIdList).isEmpty();
    }

    @Test
    void 이미_정리하고_있는_회원은_동시에_또_정리하지_않는다() {
        // given: 1분 전에 시작한 정리가 아직 진행 중
        insertMemory("사용자는 산책을 좋아한다", minutesAgo(30), vector(1, 0, 0), null);
        insertRun(minutesAgo(1), null, null);

        // when
        List<UUID> dueMemberIdList = memoryOrganizeService.findDueMembers(10);

        // then
        assertThat(dueMemberIdList).isEmpty();
    }

    @Test
    void 오늘_세_번_실패한_회원은_오늘_더_정리하지_않는다() {
        // given
        insertMemory("사용자는 산책을 좋아한다", minutesAgo(30), vector(1, 0, 0), null);
        Instant failedAt = Instant.now().minus(Duration.ofSeconds(10));
        for (int i = 0; i < 3; i++) {
            insertRun(failedAt, failedAt, "failed");
        }

        // when
        List<UUID> dueMemberIdList = memoryOrganizeService.findDueMembers(10);

        // then
        assertThat(dueMemberIdList).isEmpty();
    }

    @Test
    void 오늘_두_번_실패한_회원은_한_번_더_정리한다() {
        // given
        insertMemory("사용자는 산책을 좋아한다", minutesAgo(30), vector(1, 0, 0), null);
        Instant failedAt = Instant.now().minus(Duration.ofSeconds(10));
        for (int i = 0; i < 2; i++) {
            insertRun(failedAt, failedAt, "failed");
        }

        // when
        List<UUID> dueMemberIdList = memoryOrganizeService.findDueMembers(10);

        // then
        assertThat(dueMemberIdList).containsExactly(userId);
    }

    @Test
    void 기억_저장_동의를_철회한_회원은_정리하지_않는다() {
        // given
        insertMemory("사용자는 산책을 좋아한다", minutesAgo(30), vector(1, 0, 0), null);
        ADMIN.sql("update public.privacy_consents set revoked_at = now() where user_id = :u").param("u", userId).update();

        // when
        List<UUID> dueMemberIdList = memoryOrganizeService.findDueMembers(10);

        // then
        assertThat(dueMemberIdList).isEmpty();
    }

    @Test
    void AI에_보내지_않은_기억을_합치라는_답이_오면_기억은_그대로_두고_실패로_남긴다() {
        // given
        UUID memory = insertMemory("사용자는 산책을 좋아한다", minutesAgo(30), vector(1, 0, 0), null);
        String unknown = UUID.randomUUID().toString();
        replyPlan(Map.of("chat_summary", "", "groups", List.of(Map.of("ids", List.of(memory.toString(), unknown), "summary", "합침")),
                "discard", List.of()));

        // when
        memoryOrganizeWorker.run();

        // then: 기억은 그대로, 작업 기록은 실패
        assertThat(memoryRow(memory).get("status")).isEqualTo("ready");
        String outcome = ADMIN.sql("select outcome from public.context_worker_runs where user_id = :u").param("u", userId)
                .query(String.class).single();
        assertThat(outcome).isEqualTo("failed");
    }

    @Test
    void 정리하는_동안_기억이_바뀌면_정리_결과를_저장하지_않는다() {
        // given: 정리를 시작한 뒤 기억이 바뀜(사용자가 지우는 등)
        UUID memory = insertMemory("사용자는 산책을 좋아한다", minutesAgo(30), vector(1, 0, 0), null);
        MemoryOrganizeJobResult jobResult = memoryOrganizeService.claim(userId).orElseThrow();
        ADMIN.sql("update public.conversation_memories set updated_at = now() where id = :id").param("id", memory).update();

        // when
        boolean saved = memoryOrganizeService.complete(jobResult, MemoryOrganizePlan.keep(""), "openai/gpt-6-luna", "context-merge-v1");

        // then
        assertThat(saved).isFalse();
    }

    @Test
    void 정리하는_동안_대화_요약이_바뀌면_정리_결과를_저장하지_않는다() {
        // given: 정리를 시작한 뒤 대화 직후 정리 등으로 대화 요약 버전이 오름
        insertMemory("사용자는 산책을 좋아한다", minutesAgo(30), vector(1, 0, 0), null);
        MemoryOrganizeJobResult jobResult = memoryOrganizeService.claim(userId).orElseThrow();
        ADMIN.sql("update public.chat_context_state set revision = revision + 1 where user_id = :u").param("u", userId).update();

        // when
        boolean saved = memoryOrganizeService.complete(jobResult, MemoryOrganizePlan.keep(""), "openai/gpt-6-luna", "context-merge-v1");

        // then
        assertThat(saved).isFalse();
    }

    @Test
    void 한_회원을_정리할_때_다른_회원의_기억은_가져오지_않는다() {
        // given: 다른 회원만 정리할 기억이 있음
        UUID other = UUID.randomUUID();
        insertMember(other, null);
        insertConsent(other);
        MemoryCipher otherCipher = MemoryCipher.of(TestCiphers.vectorKeys(), other);
        insertMemoryFor(other, otherCipher, "다른 사람 기억", minutesAgo(30), vector(1, 0, 0), null);

        // when
        Optional<MemoryOrganizeJobResult> optionalJobResult = memoryOrganizeService.claim(userId);

        // then: 내 정리에는 다른 회원의 기억이 없음
        assertThat(optionalJobResult).isPresent();
        assertThat(optionalJobResult.get().getMemories()).isEmpty();
    }

    private static Instant minutesAgo(int minutes) {
        return Instant.now().minus(Duration.ofMinutes(minutes));
    }

    /** 앞 세 칸만 값이 있는 검색용 숫자(거리 비교용) */
    private static String vector(double x, double y, double z) {
        return "[" + x + "," + y + "," + z + "]";
    }

    private void replyPlan(Map<String, Object> plan) {
        String answer = jsonMapper.writeValueAsString(plan);
        String text = jsonMapper.writeValueAsString(answer);
        AI.reply(200, """
                {"status":"completed","output":[{"type":"message","content":[{"type":"output_text","text":%s}]}]}"""
                .formatted(text));
    }

    private void replyEmbedding() {
        String values = IntStream.range(0, 1536).mapToObj(i -> "0.01").collect(Collectors.joining(","));
        AI.reply(200, "{\"model\":\"openai/text-embedding-3-large\",\"data\":[{\"embedding\":[" + values + "]}]}");
    }

    /** 이번 테스트에서 처음 보낸 정리 요청의 입력 JSON */
    private JsonNode planInput() {
        FakeAiServer.Received request = AI.received().get(requestsBefore);
        JsonNode body = jsonMapper.readTree(request.getBody());
        String input = body.path("input").get(0).path("content").asString();
        return jsonMapper.readTree(input);
    }

    private void insertMember(UUID id, Instant withdrawnAt) {
        Timestamp withdrawn = withdrawnAt == null ? null : Timestamp.from(withdrawnAt);
        ADMIN.sql("insert into public.members (user_id, withdrawn_at) values (:u, :w)").param("u", id).param("w", withdrawn).update();
    }

    private void insertConsent(UUID id) {
        ADMIN.sql("""
                insert into public.privacy_consents (user_id, version, privacy_accepted, sensitive_accepted)
                values (:u, :v, true, true)""").param("u", id).param("v", CONSENT_VERSION).update();
    }

    private UUID insertBatch() {
        UUID id = UUID.randomUUID();
        ADMIN.sql("insert into public.conversation_batches (user_id, id) values (:u, :id)").param("u", userId).param("id", id).update();
        return id;
    }

    private void insertMessage(UUID batchId, String role, String content, Instant createdAt) {
        EncryptedContent encrypted = cipher.encryptContent(content);
        ADMIN.sql("""
                insert into public.conversation_messages (user_id, id, batch_id, role, content, created_at, content_key_version, content_hash)
                values (:u, :id, :b, :role, :content, :at, :v, :hash)""")
                .param("u", userId).param("id", UUID.randomUUID()).param("b", batchId).param("role", role)
                .param("content", encrypted.getContent()).param("at", Timestamp.from(createdAt))
                .param("v", encrypted.getKeyVersion()).param("hash", encrypted.getHash())
                .update();
    }

    /** 완료된 기억(요약은 회원 키로 암호화). nightlyReviewedAt이 오늘이면 오늘 새벽 정리에서 이미 본 기억 */
    private UUID insertMemory(String summary, Instant createdAt, String embedding, Instant nightlyReviewedAt) {
        return insertMemoryFor(userId, cipher, summary, createdAt, embedding, nightlyReviewedAt);
    }

    private UUID insertMemoryFor(UUID owner, MemoryCipher ownerCipher, String summary, Instant createdAt, String embedding,
            Instant nightlyReviewedAt) {
        UUID id = UUID.randomUUID();
        EncryptedField encrypted = ownerCipher.encryptSummary(SummaryTable.CONVERSATION_MEMORIES, summary);
        Timestamp reviewed = nightlyReviewedAt == null ? null : Timestamp.from(nightlyReviewedAt);
        String sourceKey = sha256Hex("conversation:" + UUID.randomUUID());
        ADMIN.sql("""
                insert into public.conversation_memories
                  (id, user_id, source_key, status, summary, summary_key_version, embedding, created_at, updated_at, nightly_reviewed_at)
                values (:id, :u, :key, 'ready', :summary, :v, :embedding, :at, :at, :reviewed)""")
                .param("id", id).param("u", owner).param("key", sourceKey).param("summary", encrypted.getValue())
                .param("v", encrypted.getKeyVersion()).param("embedding", embedding).param("at", Timestamp.from(createdAt))
                .param("reviewed", reviewed)
                .update();
        return id;
    }

    /** 작업 기록(새벽 정리). completedAt이 없으면 시작 뒤 2분까지 진행 중 */
    private void insertRun(Instant createdAt, Instant completedAt, String outcome) {
        Timestamp completed = completedAt == null ? null : Timestamp.from(completedAt);
        ADMIN.sql("""
                insert into public.context_worker_runs (user_id, token_hash, nightly, created_at, expires_at, claimed_at, completed_at, outcome)
                values (:u, :hash, true, :at, :expires, :at, :completed, :outcome)""")
                .param("u", userId).param("hash", sha256Hex(UUID.randomUUID().toString())).param("at", Timestamp.from(createdAt))
                .param("expires", Timestamp.from(createdAt.plus(Duration.ofMinutes(2)))).param("completed", completed)
                .param("outcome", outcome)
                .update();
    }

    private Map<String, Object> memoryRow(UUID id) {
        return ADMIN.sql("select * from public.conversation_memories where id = :id").param("id", id).query().singleRow();
    }

    private String decryptMemory(Map<String, Object> row) {
        return cipher.decryptSummary(SummaryTable.CONVERSATION_MEMORIES, (String) row.get("summary"),
                ((Number) row.get("summary_key_version")).intValue());
    }

    private List<UUID> ids(String sql) {
        return ADMIN.sql(sql).query(UUID.class).list();
    }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
