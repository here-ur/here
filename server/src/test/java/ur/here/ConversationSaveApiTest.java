package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 대화 저장 API(POST /api/conversations). 가짜 로그인 서버와 실제 Postgres로 확인한다.
 */
class ConversationSaveApiTest extends MemoryApiDbTest {

    private static final String PATH = "/api/conversations";
    private static final String BATCH_ID = "11111111-1111-4111-8111-111111111111";
    private static final String MESSAGE_ID = "22222222-2222-4222-8222-222222222222";
    private static final String INVALID = "{\"error\":\"대화 기록 형식을 확인해 주세요.\"}";
    private static final String SAVE_FAILED = "{\"error\":\"대화 기록을 저장하지 못했어요.\"}";

    @BeforeEach
    void agree() {
        insertConsent(userId, CONSENT_VERSION);
    }

    @Test
    void 저장한_대화를_이전_대화로_다시_본다() {
        // given
        HttpResponse<String> saved = post(PATH, batch(BATCH_ID, message(MESSAGE_ID, "오늘 산책했어")));

        // when
        HttpResponse<String> history = get(PATH);

        // then
        assertThat(saved.statusCode()).isEqualTo(200);
        assertBody(saved, "{\"saved\":true}");
        assertThat(history.body()).contains(MESSAGE_ID).contains("오늘 산책했어");
    }

    @Test
    void 대화_원문은_암호화해서_저장한다() {
        // when
        post(PATH, batch(BATCH_ID, message(MESSAGE_ID, "오늘 산책했어")));

        // then
        Map<String, Object> row = messagesOf(userId).getFirst();
        assertThat(row.get("content").toString()).doesNotContain("산책");
        assertThat(((Number) row.get("content_key_version")).intValue()).isEqualTo(1);
    }

    @Test
    void 같은_묶음을_다시_보내도_한_번만_저장한다() {
        // given
        String batch = batch(BATCH_ID, message(MESSAGE_ID, "오늘 산책했어"));
        post(PATH, batch);

        // when
        HttpResponse<String> response = post(PATH, batch);

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(messagesOf(userId)).hasSize(1);
    }

    @Test
    void 이미_저장한_묶음_ID로_다른_내용을_보내면_저장하지_않는다() {
        // given
        post(PATH, batch(BATCH_ID, message(MESSAGE_ID, "오늘 산책했어")));

        // when
        String otherMessageId = UUID.randomUUID().toString();
        HttpResponse<String> response = post(PATH, batch(BATCH_ID, message(otherMessageId, "다른 말")));

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertBody(response, SAVE_FAILED);
        assertThat(messagesOf(userId)).hasSize(1);
    }

    @Test
    void 이미_저장한_말_ID로_다른_내용을_보내면_묶음_전체를_저장하지_않는다() {
        // given
        post(PATH, batch(BATCH_ID, message(MESSAGE_ID, "오늘 산책했어")));
        String otherBatchId = UUID.randomUUID().toString();

        // when
        HttpResponse<String> response = post(PATH, batch(otherBatchId, message(MESSAGE_ID, "바뀐 말")));

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(get(PATH).body()).contains("오늘 산책했어").doesNotContain("바뀐 말");
    }

    @Test
    void 다른_회원과_같은_ID로_저장해도_다른_회원의_대화는_그대로다() {
        // given
        insertMessageWithId(otherUserId, UUID.fromString(MESSAGE_ID), "다른 회원의 말");
        List<Map<String, Object>> otherMessages = messagesOf(otherUserId);

        // when
        HttpResponse<String> response = post(PATH, batch(BATCH_ID, message(MESSAGE_ID, "내 말")));

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(messagesOf(otherUserId)).isEqualTo(otherMessages);
        assertThat(get(PATH).body()).contains("내 말").doesNotContain("다른 회원의 말");
    }

    @Test
    void 본문에_다른_회원_ID를_넣어도_로그인한_회원의_대화로_저장한다() {
        // given
        String body = """
                {"id":"%s","userId":"%s","user_id":"%s","messages":[%s]}"""
                .formatted(BATCH_ID, otherUserId, otherUserId, message(MESSAGE_ID, "내 말"));

        // when
        post(PATH, body);

        // then
        assertThat(messagesOf(userId)).hasSize(1);
        assertThat(messagesOf(otherUserId)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "null", "[]", "{}",
            "{\"id\":\"abc\",\"messages\":[]}",
            "{\"id\":\"11111111-1111-4111-8111-111111111111\",\"messages\":[]}",
            "{\"id\":\"11111111-1111-4111-8111-111111111111\",\"messages\":[{\"id\":\"22222222-2222-4222-8222-222222222222\","
                    + "\"role\":\"system\",\"content\":\"말\",\"at\":1781578800000}]}",
            "{\"id\":\"11111111-1111-4111-8111-111111111111\",\"messages\":[{\"id\":\"22222222-2222-4222-8222-222222222222\","
                    + "\"role\":\"user\",\"content\":1,\"at\":1781578800000}]}"
    })
    void 형식이_다른_대화는_저장하지_않는다(String body) {
        // when
        HttpResponse<String> response = post(PATH, body);

        // then
        assertThat(response.statusCode()).isEqualTo(400);
        assertBody(response, INVALID);
    }

    @Test
    void 대화_저장에_동의하지_않은_회원의_대화는_저장하지_않는다() {
        // given
        ADMIN.sql("delete from public.privacy_consents where user_id = :u").param("u", userId).update();

        // when
        HttpResponse<String> response = post(PATH, batch(BATCH_ID, message(MESSAGE_ID, "내 말")));

        // then
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(messagesOf(userId)).isEmpty();
    }

    @Test
    void 로그인하지_않으면_대화를_저장할_수_없다() {
        // when
        HttpResponse<String> response = postWithoutLogin(PATH, batch(BATCH_ID, message(MESSAGE_ID, "내 말")));

        // then
        assertThat(response.statusCode()).isEqualTo(401);
    }

    private static String batch(String id, String message) {
        return "{\"id\":\"%s\",\"messages\":[%s]}".formatted(id, message);
    }

    private static String message(String id, String content) {
        long at = NOW.minusSeconds(60).toEpochMilli();
        return "{\"id\":\"%s\",\"role\":\"user\",\"content\":\"%s\",\"at\":%d}".formatted(id, content, at);
    }

    private void insertMessageWithId(UUID owner, UUID messageId, String content) {
        UUID insertedId = insertMessage(owner, "user", content, NOW.minusSeconds(120));
        ADMIN.sql("update public.conversation_messages set id = :id where user_id = :u and id = :old")
                .param("id", messageId).param("u", owner).param("old", insertedId).update();
    }

    private static List<Map<String, Object>> messagesOf(UUID owner) {
        return ADMIN.sql("select id, content, content_key_version from public.conversation_messages where user_id = :u")
                .param("u", owner).query().listOfRows();
    }
}
