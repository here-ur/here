package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import ur.here.common.crypto.EncryptedField;
import ur.here.common.crypto.TestCiphers;
import ur.here.memory.domain.dto.EncryptedContent;
import ur.here.memory.domain.enums.SummaryTable;
import ur.here.memory.service.MemoryCipher;

/**
 * 기억 기능이 켜진 서버의 조회 API(GET /api/memory-consent, /api/memories, /api/conversations).
 * 응답은 이관 전 Next와 같아야 한다.
 */
@TestPropertySource(properties = {
        "here.memory.enabled=true",
        "here.crypto.current-key-version=1",
        "here.crypto.keys.1=" + TestCiphers.KEY_1,
        "here.crypto.hmac-key=" + TestCiphers.HMAC_KEY
})
class MemoryApiTest extends ApiDbTest {

    private static final Duration KEPT = Duration.ofDays(30);
    private static final String HISTORY_FAILED = "{\"error\":\"이전 대화를 불러오지 못했어요. 다시 시도해 주세요.\"}";
    private static final String WRONG_CURSOR = "{\"error\":\"기록 위치를 확인해 주세요.\"}";

    // ── 동의 상태

    @Test
    void 지금_동의에_동의한_회원에게는_다시_묻지_않는다() {
        // given
        insertConsent(userId, CONSENT_VERSION);

        // when
        HttpResponse<String> response = get("/api/memory-consent");

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertBody(response, "{\"required\":false,\"version\":\"test-v2\"}");
    }

    @Test
    void 동의하지_않은_회원에게는_동의를_받아야_한다() {
        // given: 다른 회원만 동의함
        insertConsent(otherUserId, CONSENT_VERSION);

        // when
        HttpResponse<String> response = get("/api/memory-consent");

        // then
        assertBody(response, "{\"required\":true,\"version\":\"test-v2\"}");
    }

    @Test
    void 대화_저장이_빠진_예전_동의만_있으면_다시_동의를_받는다() {
        // given
        insertConsent(userId, OLD_CONSENT_VERSION);

        // when
        HttpResponse<String> response = get("/api/memory-consent");

        // then
        assertBody(response, "{\"required\":true,\"version\":\"test-v2\"}");
    }

    @Test
    void 동의_상태를_읽지_못하면_503으로_답한다() {
        // given / when
        HttpResponse<String> response = getWhileTableIsMissing("privacy_consents", "/api/memory-consent");

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertBody(response, "{\"error\":\"동의 상태를 확인하지 못했어요.\"}");
    }

    // ── 기억 목록

    @Test
    void 내_기억을_풀어서_최근_것부터_보여_준다() {
        // given
        insertConsent(userId, CONSENT_VERSION);
        UUID older = insertReadyMemory(userId, "산책을 좋아한다", NOW.minusSeconds(600));
        UUID newer = insertMemory(userId, "failed", NOW.minusSeconds(60));

        // when
        HttpResponse<String> response = get("/api/memories");

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertBody(response, "{\"enabled\":true,\"available\":true,\"memories\":["
                + "{\"id\":\"" + newer + "\",\"status\":\"failed\",\"created_at\":\"2026-12-16T02:59:00Z\","
                + "\"updated_at\":\"2026-12-16T02:59:00Z\",\"summary\":\"\"},"
                + "{\"id\":\"" + older + "\",\"status\":\"ready\",\"created_at\":\"2026-12-16T02:50:00Z\","
                + "\"updated_at\":\"2026-12-16T02:50:00Z\",\"summary\":\"산책을 좋아한다\"}]}");
    }

    @Test
    void 지운_기억과_다른_회원의_기억은_보여_주지_않는다() {
        // given
        insertConsent(userId, CONSENT_VERSION);
        insertMemory(userId, "deleted", NOW);
        insertReadyMemory(otherUserId, "다른 회원의 기억", NOW);

        // when
        HttpResponse<String> response = get("/api/memories");

        // then
        assertBody(response, "{\"enabled\":true,\"available\":true,\"memories\":[]}");
    }

    @Test
    void 기억은_최근_100개까지만_보여_준다() {
        // given
        for (int i = 0; i < 101; i++) {
            insertMemory(userId, "skipped", NOW.minusSeconds(i));
        }

        // when
        JsonNode body = JSON_MAPPER.readTree(get("/api/memories").body());

        // then
        assertThat(body.get("memories").size()).isEqualTo(100);
    }

    @Test
    void 동의하지_않았으면_기억이_꺼져_있다고_알려_준다() {
        // given / when
        HttpResponse<String> response = get("/api/memories");

        // then
        assertBody(response, "{\"enabled\":false,\"available\":true,\"memories\":[]}");
    }

    @Test
    void 예전_동의만_있어도_기억은_켜져_있다() {
        // given
        insertConsent(userId, OLD_CONSENT_VERSION);

        // when
        HttpResponse<String> response = get("/api/memories");

        // then
        assertBody(response, "{\"enabled\":true,\"available\":true,\"memories\":[]}");
    }

    @Test
    void 풀_수_없는_기억이_있으면_503으로_답한다() {
        // given: 다른 회원의 키로 암호화된 기억
        UUID memoryId = insertReadyMemory(userId, "산책을 좋아한다", NOW);
        EncryptedField foreignSummary = encryptSummary(otherUserId, "산책을 좋아한다");
        ADMIN.sql("update public.conversation_memories set summary = :s where id = :id")
                .param("s", foreignSummary.getValue()).param("id", memoryId).update();

        // when
        HttpResponse<String> response = get("/api/memories");

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertBody(response, "{\"error\":\"기억을 불러오지 못했어요.\"}");
    }

    // ── 이전 대화

    @Test
    void 이전_대화를_풀어서_말한_순서로_보여_준다() {
        // given
        insertConsent(userId, CONSENT_VERSION);
        Instant spokenAt = NOW.minusSeconds(60);
        UUID question = insertMessage(userId, "user", "오늘 뭐 했어?", spokenAt);
        UUID answer = insertMessage(userId, "assistant", "창밖을 봤어", spokenAt.plusSeconds(1));

        // when
        HttpResponse<String> response = get("/api/conversations");

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertBody(response, "{\"messages\":["
                + "{\"id\":\"" + question + "\",\"role\":\"user\",\"content\":\"오늘 뭐 했어?\",\"at\":" + spokenAt.toEpochMilli() + "},"
                + "{\"id\":\"" + answer + "\",\"role\":\"assistant\",\"content\":\"창밖을 봤어\",\"at\":"
                + spokenAt.plusSeconds(1).toEpochMilli() + "}],\"cursor\":null}");
    }

    @Test
    void 대화가_30개보다_많으면_받은_위치로_이어서_볼_수_있다() {
        // given: 35줄. 시각은 마이크로초까지 있다
        insertConsent(userId, CONSENT_VERSION);
        Instant first = Instant.parse("2026-12-15T03:00:00.123456Z");
        for (int i = 0; i < 35; i++) {
            insertMessage(userId, "user", "말 " + i, first.plusSeconds(i));
        }

        // when
        JsonNode latestPage = JSON_MAPPER.readTree(get("/api/conversations").body());
        JsonNode cursor = latestPage.get("cursor");
        JsonNode previousPage = history(cursor.get("at").asString(), cursor.get("id").asString());

        // then
        assertThat(contents(latestPage)).hasSize(30).startsWith("말 5").endsWith("말 34");
        assertThat(contents(previousPage)).containsExactly("말 0", "말 1", "말 2", "말 3", "말 4");
        assertThat(previousPage.get("cursor").isNull()).isTrue();
    }

    @Test
    void 대화가_딱_30개면_다음_쪽이_없다() {
        // given
        insertConsent(userId, CONSENT_VERSION);
        for (int i = 0; i < 30; i++) {
            insertMessage(userId, "user", "말 " + i, NOW.minusSeconds(i));
        }

        // when
        JsonNode page = JSON_MAPPER.readTree(get("/api/conversations").body());

        // then
        assertThat(contents(page)).hasSize(30);
        assertThat(page.get("cursor").isNull()).isTrue();
    }

    @Test
    void 같은_시각의_대화도_쪽이_바뀔_때_빠지거나_겹치지_않는다() {
        // given
        insertConsent(userId, CONSENT_VERSION);
        for (int i = 0; i < 35; i++) {
            insertMessage(userId, "user", "말 " + i, NOW.minusSeconds(60));
        }

        // when
        JsonNode latestPage = JSON_MAPPER.readTree(get("/api/conversations").body());
        JsonNode cursor = latestPage.get("cursor");
        JsonNode previousPage = history(cursor.get("at").asString(), cursor.get("id").asString());

        // then
        List<String> all = new ArrayList<>(contents(latestPage));
        all.addAll(contents(previousPage));
        assertThat(all).hasSize(35).doesNotHaveDuplicates();
    }

    @Test
    void 이관_전에_받은_위치로도_이어서_볼_수_있다() {
        // given
        insertConsent(userId, CONSENT_VERSION);
        insertMessage(userId, "user", "앞선 말", Instant.parse("2026-12-15T03:00:00.123455Z"));
        UUID shown = insertMessage(userId, "user", "이미 본 말", Instant.parse("2026-12-15T03:00:00.123456Z"));

        // when: Supabase가 주던 시각 표기
        JsonNode page = history("2026-12-15T03:00:00.123456+00:00", shown.toString());

        // then
        assertThat(contents(page)).containsExactly("앞선 말");
    }

    @Test
    void 보관_기간_30일이_지난_대화는_보여_주지_않는다() {
        // given
        insertConsent(userId, CONSENT_VERSION);
        insertMessage(userId, "user", "딱 30일 된 말", NOW.minus(KEPT));
        insertMessage(userId, "user", "아직 남은 말", NOW.minus(KEPT).plusSeconds(1));

        // when
        JsonNode page = JSON_MAPPER.readTree(get("/api/conversations").body());

        // then
        assertThat(contents(page)).containsExactly("아직 남은 말");
    }

    @Test
    void 다른_회원의_대화는_보여_주지_않는다() {
        // given
        insertConsent(userId, CONSENT_VERSION);
        UUID otherMessage = insertMessage(otherUserId, "user", "다른 회원의 말", NOW.minusSeconds(60));

        // when
        HttpResponse<String> latest = get("/api/conversations");
        JsonNode afterOtherCursor = history(NOW.toString(), otherMessage.toString());

        // then
        assertBody(latest, "{\"messages\":[],\"cursor\":null}");
        assertThat(contents(afterOtherCursor)).isEmpty();
    }

    @Test
    void 대화_저장에_동의하지_않았으면_동의가_필요하다고_알려_준다() {
        // given
        insertConsent(userId, OLD_CONSENT_VERSION);

        // when
        HttpResponse<String> response = get("/api/conversations");

        // then
        assertThat(response.statusCode()).isEqualTo(403);
        assertBody(response, "{\"error\":\"변경된 개인정보 이용 동의를 확인해 주세요.\",\"code\":\"consent_required\"}");
    }

    @Test
    void 위치가_하나만_있거나_형식이_틀리면_400으로_답한다() {
        // given
        insertConsent(userId, CONSENT_VERSION);

        // when
        HttpResponse<String> onlyTime = get("/api/conversations?before=2026-12-15T03:00:00Z");
        HttpResponse<String> wrongId = get("/api/conversations?before=2026-12-15T03:00:00Z&id=abc");

        // then
        assertThat(onlyTime.statusCode()).isEqualTo(400);
        assertBody(onlyTime, WRONG_CURSOR);
        assertThat(wrongId.statusCode()).isEqualTo(400);
        assertBody(wrongId, WRONG_CURSOR);
    }

    @Test
    void 동의를_읽지_못하면_기록_설정을_확인하지_못했다고_답한다() {
        // given / when
        HttpResponse<String> response = getWhileTableIsMissing("privacy_consents", "/api/conversations");

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertBody(response, "{\"error\":\"기록 설정을 확인하지 못했어요.\"}");
    }

    @Test
    void 대화를_읽지_못하면_503으로_답한다() {
        // given
        insertConsent(userId, CONSENT_VERSION);

        // when
        HttpResponse<String> response = getWhileTableIsMissing("conversation_messages", "/api/conversations");

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertBody(response, HISTORY_FAILED);
    }

    @Test
    void 풀_수_없는_대화가_있으면_503으로_답한다() {
        // given: 다른 회원의 키로 암호화된 대화
        insertConsent(userId, CONSENT_VERSION);
        UUID messageId = insertMessage(userId, "user", "안녕", NOW.minusSeconds(60));
        EncryptedContent foreignContent = cipherOf(otherUserId).encryptContent("안녕");
        ADMIN.sql("update public.conversation_messages set content = :c where id = :id")
                .param("c", foreignContent.getContent()).param("id", messageId).update();

        // when
        HttpResponse<String> response = get("/api/conversations");

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertBody(response, HISTORY_FAILED);
    }

    @Test
    void 로그인하지_않으면_조회할_수_없다() {
        // given / when / then
        assertThat(getWithoutLogin("/api/memory-consent").statusCode()).isEqualTo(401);
        assertThat(getWithoutLogin("/api/memories").statusCode()).isEqualTo(401);
        assertThat(getWithoutLogin("/api/conversations").statusCode()).isEqualTo(401);
    }

    private JsonNode history(String before, String id) {
        String encodedBefore = URLEncoder.encode(before, StandardCharsets.UTF_8);
        HttpResponse<String> response = get("/api/conversations?before=" + encodedBefore + "&id=" + id);
        assertThat(response.statusCode()).isEqualTo(200);
        return JSON_MAPPER.readTree(response.body());
    }

    private List<String> contents(JsonNode page) {
        List<String> contents = new ArrayList<>();
        for (JsonNode message : page.get("messages")) {
            contents.add(message.get("content").asString());
        }
        return contents;
    }

    private MemoryCipher cipherOf(UUID owner) {
        return MemoryCipher.of(TestCiphers.vectorKeys(), owner);
    }

    private EncryptedField encryptSummary(UUID owner, String summary) {
        return cipherOf(owner).encryptSummary(SummaryTable.CONVERSATION_MEMORIES, summary);
    }

    private void insertConsent(UUID owner, String version) {
        ADMIN.sql("""
                insert into public.privacy_consents (user_id, version, privacy_accepted, sensitive_accepted)
                values (:u, :v, true, true)""")
                .param("u", owner).param("v", version).update();
    }

    /** 앱처럼 회원 키로 암호화해 넣는다 */
    private UUID insertMessage(UUID owner, String role, String content, Instant createdAt) {
        UUID id = UUID.randomUUID();
        UUID batchId = UUID.randomUUID();
        EncryptedContent encrypted = cipherOf(owner).encryptContent(content);
        ADMIN.sql("insert into public.conversation_batches (user_id, id) values (:u, :id)")
                .param("u", owner).param("id", batchId).update();
        ADMIN.sql("""
                insert into public.conversation_messages (user_id, id, batch_id, role, content, created_at, content_key_version, content_hash)
                values (:u, :id, :b, :role, :content, :at, :v, :hash)""")
                .param("u", owner).param("id", id).param("b", batchId).param("role", role)
                .param("content", encrypted.getContent()).param("at", Timestamp.from(createdAt))
                .param("v", encrypted.getKeyVersion()).param("hash", encrypted.getHash())
                .update();
        return id;
    }

    private UUID insertReadyMemory(UUID owner, String summary, Instant at) {
        UUID id = UUID.randomUUID();
        EncryptedField encrypted = encryptSummary(owner, summary);
        ADMIN.sql("""
                insert into public.conversation_memories
                  (id, user_id, source_key, status, summary, summary_key_version, embedding, created_at, updated_at)
                values (:id, :u, repeat(replace(cast(:id as text), '-', ''), 2), 'ready', :s, :v, '[1]', :at, :at)""")
                .param("id", id).param("u", owner).param("s", encrypted.getValue()).param("v", encrypted.getKeyVersion())
                .param("at", Timestamp.from(at)).update();
        return id;
    }

    /** 요약이 없는 기억 행 */
    private UUID insertMemory(UUID owner, String status, Instant at) {
        UUID id = UUID.randomUUID();
        ADMIN.sql("""
                insert into public.conversation_memories (id, user_id, source_key, status, created_at, updated_at)
                values (:id, :u, repeat(replace(cast(:id as text), '-', ''), 2), :s, :at, :at)""")
                .param("id", id).param("u", owner).param("s", status).param("at", Timestamp.from(at)).update();
        return id;
    }
}
