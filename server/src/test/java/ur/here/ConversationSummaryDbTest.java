package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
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
import ur.here.common.crypto.TestCiphers;
import ur.here.memory.controller.port.ConversationMemoryService;
import ur.here.memory.domain.dto.CandidateBatchResult;
import ur.here.memory.domain.dto.EncryptedContent;
import ur.here.memory.domain.dto.SummaryJobResult;
import ur.here.memory.domain.enums.SummaryTable;
import ur.here.memory.service.ConversationSummaryWorker;
import ur.here.memory.service.MemoryCipher;

/**
 * 대화 요약 작업(예전 DB 함수 + Next 작업자)을 실제 Postgres와 가짜 AI 서버로 확인한다.
 * 대상 고르기(탈퇴·동의·보관 기간), 요약 저장(암호화), 실패와 다시 시도, 늦게 온 결과 버리기.
 */
@SpringBootTest(properties = "HERE_AUTH_ISSUER=http://127.0.0.1:1/auth/v1")
class ConversationSummaryDbTest {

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
    private ConversationSummaryWorker conversationSummaryWorker;

    @Autowired
    private ConversationMemoryService conversationMemoryService;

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
    void 방금_저장한_대화만_바로_요약할_수_있다() {
        // given
        UUID savedBatch = insertBatch(userId);
        insertMessage(userId, savedBatch, "user", "주말에 한강에서 산책했어", minutesAgo(1));
        UUID otherBatch = insertBatch(userId);
        insertMessage(userId, otherBatch, "user", "어제 책을 읽었어", minutesAgo(10));
        replySummary("사용자는 산책했다고 말했다.");
        replyEmbedding();

        // when
        conversationSummaryWorker.runFor(userId, savedBatch);

        // then
        assertThat(memoryOf(savedBatch)).containsEntry("status", "ready");
        int memoryCount = ADMIN.sql("select count(*) from public.conversation_memories where user_id = :u")
                .param("u", userId).query(Integer.class).single();
        assertThat(memoryCount).isEqualTo(1);
    }

    @Test
    void 동의한_회원의_대화를_요약해_암호화해_저장한다() {
        // given
        UUID batch = insertBatch(userId);
        insertMessage(userId, batch, "user", "주말에 한강에서 산책했어", minutesAgo(10));
        insertMessage(userId, batch, "assistant", "산책 좋았겠다", minutesAgo(9));
        replySummary("사용자는 주말에 한강에서 산책했다고 말했다. 캐릭터는 좋았겠다고 답했다.");
        replyEmbedding();

        // when
        conversationSummaryWorker.run();

        // then: 완료, 요약은 회원 키로 암호화, 검색용 숫자와 처리 기록이 함께 남음
        Map<String, Object> memory = memoryOf(batch);
        assertThat(memory.get("status")).isEqualTo("ready");
        assertThat(memory.get("attempts")).isEqualTo(1);
        assertThat(memory.get("summary_key_version")).isEqualTo(1);
        String summary = cipher.decryptSummary(SummaryTable.CONVERSATION_MEMORIES, (String) memory.get("summary"), 1);
        assertThat(summary).isEqualTo("사용자는 주말에 한강에서 산책했다고 말했다. 캐릭터는 좋았겠다고 답했다.");
        assertThat(memory.get("embedding")).isNotNull();
        assertThat(memory.get("summary_model")).isEqualTo("openai/gpt-6-luna");
        assertThat(memory.get("prompt_version")).isEqualTo("conversation-v1");
    }

    @Test
    void AI에는_풀어낸_원문을_보낸다() {
        // given
        UUID batch = insertBatch(userId);
        insertMessage(userId, batch, "user", "주말에 한강에서 산책했어", minutesAgo(10));
        replySummary("사용자는 주말에 산책했다고 말했다.");
        replyEmbedding();

        // when
        conversationSummaryWorker.run();

        // then
        JsonNode input = summaryInput();
        assertThat(input.path("context")).isEmpty();
        assertThat(input.path("messages").get(0).path("role").asString()).isEqualTo("user");
        assertThat(input.path("messages").get(0).path("content").asString()).isEqualTo("주말에 한강에서 산책했어");
    }

    @Test
    void 바로_앞_대화_두_줄을_맥락으로_함께_보낸다() {
        // given: 앞 묶음(이미 요약됨)에 세 줄, 이번 묶음에 한 줄
        UUID earlier = insertBatch(userId);
        insertMessage(userId, earlier, "user", "첫째", minutesAgo(30));
        insertMessage(userId, earlier, "assistant", "둘째", minutesAgo(29));
        insertMessage(userId, earlier, "user", "셋째", minutesAgo(28));
        insertMemory(userId, earlier, "skipped", 1, minutesAgo(20));
        UUID batch = insertBatch(userId);
        insertMessage(userId, batch, "user", "넷째", minutesAgo(10));
        replySummary("사용자가 넷째라고 말했다.");
        replyEmbedding();

        // when
        conversationSummaryWorker.run();

        // then: 가장 가까운 두 줄을 말한 순서대로
        JsonNode context = summaryInput().path("context");
        assertThat(context).hasSize(2);
        assertThat(context.get(0).path("content").asString()).isEqualTo("둘째");
        assertThat(context.get(1).path("content").asString()).isEqualTo("셋째");
    }

    @Test
    void 탈퇴한_회원의_대화는_요약하지_않는다() {
        // given
        UUID withdrawn = UUID.randomUUID();
        insertMember(withdrawn, Instant.now());
        insertConsent(withdrawn);
        UUID batch = insertBatch(withdrawn);
        insertMessage(withdrawn, batch, "user", "안녕", minutesAgo(10));

        // when
        List<CandidateBatchResult> dueBatchList = conversationMemoryService.findDueBatches(10);

        // then
        assertThat(dueBatchList).isEmpty();
    }

    @Test
    void 동의를_철회한_회원의_대화는_요약하지_않는다() {
        // given
        UUID batch = insertBatch(userId);
        insertMessage(userId, batch, "user", "안녕", minutesAgo(10));
        ADMIN.sql("update public.privacy_consents set revoked_at = now() where user_id = :u").param("u", userId).update();

        // when
        List<CandidateBatchResult> dueBatchList = conversationMemoryService.findDueBatches(10);

        // then
        assertThat(dueBatchList).isEmpty();
    }

    @Test
    void 대화_기억을_포함하지_않은_동의_버전이면_요약하지_않는다() {
        // given: 기억만 동의한 옛 버전
        ADMIN.sql("""
                insert into public.consent_versions (version, covers_memory, covers_conversation)
                values ('memory-only', true, false) on conflict do nothing""").update();
        ADMIN.sql("update public.privacy_consents set version = 'memory-only' where user_id = :u").param("u", userId).update();
        UUID batch = insertBatch(userId);
        insertMessage(userId, batch, "user", "안녕", minutesAgo(10));

        // when
        List<CandidateBatchResult> dueBatchList = conversationMemoryService.findDueBatches(10);

        // then
        assertThat(dueBatchList).isEmpty();
    }

    @Test
    void 보관_기간이_지난_원문만_남은_묶음은_요약하지_않는다() {
        // given
        UUID batch = insertBatch(userId);
        Instant expired = minutesAgo(30 * 24 * 60 + 1);
        insertMessage(userId, batch, "user", "오래된 말", expired);

        // when
        List<CandidateBatchResult> dueBatchList = conversationMemoryService.findDueBatches(10);

        // then
        assertThat(dueBatchList).isEmpty();
    }

    @Test
    void AI가_실패하면_실패로_남긴다() {
        // given: 요청 오류(다시 보내지 않음)
        UUID batch = insertBatch(userId);
        insertMessage(userId, batch, "user", "안녕", minutesAgo(10));
        AI.reply(400, "{}");

        // when
        conversationSummaryWorker.run();

        // then
        Map<String, Object> memory = memoryOf(batch);
        assertThat(memory.get("status")).isEqualTo("failed");
        assertThat(memory.get("attempts")).isEqualTo(1);
    }

    @Test
    void 실패하고_1분이_지나면_다시_요약한다() {
        // given: 1분 1초 전에 한 번 실패
        UUID batch = insertBatch(userId);
        insertMessage(userId, batch, "user", "안녕", minutesAgo(10));
        Instant failedAt = Instant.now().minus(Duration.ofSeconds(61));
        insertMemory(userId, batch, "failed", 1, failedAt);
        replySummary("사용자가 인사했다.");
        replyEmbedding();

        // when
        conversationSummaryWorker.run();

        // then
        Map<String, Object> memory = memoryOf(batch);
        assertThat(memory.get("status")).isEqualTo("ready");
        assertThat(memory.get("attempts")).isEqualTo(2);
    }

    @Test
    void 실패하고_1분이_안_됐으면_다시_요약하지_않는다() {
        // given: 50초 전에 한 번 실패
        UUID batch = insertBatch(userId);
        insertMessage(userId, batch, "user", "안녕", minutesAgo(10));
        Instant failedAt = Instant.now().minus(Duration.ofSeconds(50));
        insertMemory(userId, batch, "failed", 1, failedAt);

        // when
        conversationSummaryWorker.run();

        // then: AI를 부르지 않고, 실패·시도 1번 그대로
        Map<String, Object> memory = memoryOf(batch);
        assertThat(memory.get("status")).isEqualTo("failed");
        assertThat(memory.get("attempts")).isEqualTo(1);
        assertThat(AI.received()).hasSize(requestsBefore);
    }

    @Test
    void 실패해서_기다리는_묶음이_많아도_차례인_새_묶음을_고른다() {
        // given: 장애로 실패해 2시간을 기다리는 묶음 30개(더 오래됨) + 오늘 새로 생긴 묶음 하나
        for (int i = 0; i < 30; i++) {
            UUID waiting = insertBatch(userId);
            insertMessage(userId, waiting, "user", "기다리는 말 " + i, minutesAgo(120));
            insertMemory(userId, waiting, "failed", 4, minutesAgo(60));
        }
        UUID fresh = insertBatch(userId);
        insertMessage(userId, fresh, "user", "새 말", minutesAgo(1));

        // when
        List<CandidateBatchResult> dueBatchList = conversationMemoryService.findDueBatches(2);

        // then: 기다리는 묶음은 건너뛰고 새 묶음을 고른다(이관 전과 같은 결과)
        assertThat(dueBatchList).extracting(CandidateBatchResult::getBatchId).containsExactly(fresh);
    }

    @Test
    void 다섯_번_실패한_묶음은_더_요약하지_않는다() {
        // given
        UUID batch = insertBatch(userId);
        insertMessage(userId, batch, "user", "안녕", minutesAgo(10));
        insertMemory(userId, batch, "failed", 5, Instant.now().minus(Duration.ofDays(1)));

        // when
        List<CandidateBatchResult> dueBatchList = conversationMemoryService.findDueBatches(10);

        // then
        assertThat(dueBatchList).isEmpty();
    }

    @Test
    void 마지막_시도가_처리_중에_멈췄으면_실패로_정리한다() {
        // given: 다섯 번째 시도를 시작한 채 3분이 지남(서버가 꺼지는 등)
        UUID batch = insertBatch(userId);
        insertMessage(userId, batch, "user", "안녕", minutesAgo(10));
        insertMemory(userId, batch, "pending", 5, minutesAgo(3));

        // when
        conversationSummaryWorker.run();

        // then
        assertThat(memoryOf(batch).get("status")).isEqualTo("failed");
        assertThat(AI.received()).hasSize(requestsBefore);
    }

    @Test
    void 원문이_열두_줄을_넘으면_AI를_부르지_않고_실패로_남긴다() {
        // given
        UUID batch = insertBatch(userId);
        for (int i = 0; i < 13; i++) {
            insertMessage(userId, batch, "user", "말 " + i, minutesAgo(30 - i));
        }

        // when
        conversationSummaryWorker.run();

        // then
        assertThat(memoryOf(batch).get("status")).isEqualTo("failed");
        assertThat(AI.received()).hasSize(requestsBefore);
    }

    @Test
    void 요약이_850자를_넘으면_실패로_남긴다() {
        // given
        UUID batch = insertBatch(userId);
        insertMessage(userId, batch, "user", "안녕", minutesAgo(10));
        replySummary("가".repeat(851));

        // when
        conversationSummaryWorker.run();

        // then
        assertThat(memoryOf(batch).get("status")).isEqualTo("failed");
    }

    @Test
    void 요약을_시작한_지_2분이_지나_온_결과는_버린다() {
        // given: 요약을 시작한 뒤 2분이 지남
        UUID batch = insertBatch(userId);
        insertMessage(userId, batch, "user", "안녕", minutesAgo(10));
        SummaryJobResult jobResult = conversationMemoryService.claim(userId, batch).orElseThrow();
        ADMIN.sql("update public.conversation_memories set updated_at = :at where id = :id")
                .param("at", Timestamp.from(minutesAgo(2))).param("id", jobResult.getMemoryId()).update();

        // when
        boolean saved = conversationMemoryService.complete(jobResult, "사용자가 인사했다.", embedding(), "openai/gpt-6-luna", "conversation-v1");

        // then
        assertThat(saved).isFalse();
        assertThat(memoryOf(batch).get("status")).isEqualTo("pending");
    }

    @Test
    void 요약하는_동안_동의를_철회하면_결과를_버린다() {
        // given
        UUID batch = insertBatch(userId);
        insertMessage(userId, batch, "user", "안녕", minutesAgo(10));
        SummaryJobResult jobResult = conversationMemoryService.claim(userId, batch).orElseThrow();
        ADMIN.sql("update public.privacy_consents set revoked_at = now() where user_id = :u").param("u", userId).update();

        // when
        boolean saved = conversationMemoryService.complete(jobResult, "사용자가 인사했다.", embedding(), "openai/gpt-6-luna", "conversation-v1");

        // then
        assertThat(saved).isFalse();
        assertThat(memoryOf(batch).get("status")).isEqualTo("pending");
    }

    @Test
    void 다른_회원의_묶음으로는_요약을_시작할_수_없다() {
        // given: 다른 회원의 묶음
        UUID other = UUID.randomUUID();
        insertMember(other, null);
        insertConsent(other);
        UUID otherBatch = insertBatch(other);
        insertMessage(other, otherBatch, "user", "남의 말", minutesAgo(10));

        // when
        Optional<SummaryJobResult> optionalJobResult = conversationMemoryService.claim(userId, otherBatch);

        // then
        assertThat(optionalJobResult).isEmpty();
    }

    private static Instant minutesAgo(int minutes) {
        return Instant.now().minus(Duration.ofMinutes(minutes));
    }

    private static float[] embedding() {
        float[] values = new float[1536];
        Arrays.fill(values, 0.01f);
        return values;
    }

    private void replySummary(String summary) {
        String answer = jsonMapper.writeValueAsString(Map.of("summary", summary));
        String text = jsonMapper.writeValueAsString(answer);
        AI.reply(200, """
                {"status":"completed","output":[{"type":"message","content":[{"type":"output_text","text":%s}]}]}"""
                .formatted(text));
    }

    private void replyEmbedding() {
        String values = IntStream.range(0, 1536).mapToObj(i -> "0.01").collect(Collectors.joining(","));
        AI.reply(200, "{\"model\":\"openai/text-embedding-3-large\",\"data\":[{\"embedding\":[" + values + "]}]}");
    }

    /** 이번 테스트에서 처음 보낸 요약 요청의 입력 JSON */
    private JsonNode summaryInput() {
        FakeAiServer.Received request = AI.received().get(requestsBefore);
        JsonNode body = jsonMapper.readTree(request.getBody());
        String input = body.path("input").get(0).path("content").asString();
        return jsonMapper.readTree(input);
    }

    private void insertMember(UUID id, Instant withdrawnAt) {
        Timestamp withdrawn = withdrawnAt == null ? null : Timestamp.from(withdrawnAt);
        ADMIN.sql("insert into public.members (user_id, withdrawn_at) values (:u, :w)")
                .param("u", id).param("w", withdrawn).update();
    }

    private void insertConsent(UUID id) {
        ADMIN.sql("""
                insert into public.privacy_consents (user_id, version, privacy_accepted, sensitive_accepted)
                values (:u, :v, true, true)""")
                .param("u", id).param("v", CONSENT_VERSION).update();
    }

    private UUID insertBatch(UUID owner) {
        UUID id = UUID.randomUUID();
        ADMIN.sql("insert into public.conversation_batches (user_id, id) values (:u, :id)")
                .param("u", owner).param("id", id).update();
        return id;
    }

    /** 앱처럼 회원 키로 암호화해 넣는다 */
    private void insertMessage(UUID owner, UUID batchId, String role, String content, Instant createdAt) {
        MemoryCipher ownerCipher = MemoryCipher.of(TestCiphers.vectorKeys(), owner);
        EncryptedContent encrypted = ownerCipher.encryptContent(content);
        ADMIN.sql("""
                insert into public.conversation_messages (user_id, id, batch_id, role, content, created_at, content_key_version, content_hash)
                values (:u, :id, :b, :role, :content, :at, :v, :hash)""")
                .param("u", owner).param("id", UUID.randomUUID()).param("b", batchId).param("role", role)
                .param("content", encrypted.getContent()).param("at", Timestamp.from(createdAt))
                .param("v", encrypted.getKeyVersion()).param("hash", encrypted.getHash())
                .update();
    }

    /** 이미 시도한 기억 행(요약 없음) */
    private void insertMemory(UUID owner, UUID batchId, String status, int attempts, Instant updatedAt) {
        ADMIN.sql("""
                insert into public.conversation_memories (user_id, source_key, status, attempts, updated_at)
                values (:u, encode(sha256(convert_to('conversation:' || cast(:b as text), 'UTF8')), 'hex'), :s, :a, :at)""")
                .param("u", owner).param("b", batchId).param("s", status).param("a", attempts)
                .param("at", Timestamp.from(updatedAt))
                .update();
    }

    private Map<String, Object> memoryOf(UUID batchId) {
        return ADMIN.sql("""
                select * from public.conversation_memories
                where source_key = encode(sha256(convert_to('conversation:' || cast(:b as text), 'UTF8')), 'hex')""")
                .param("b", batchId).query().singleRow();
    }
}
