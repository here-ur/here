package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * 기억 동의와 철회(POST·DELETE /api/memory-consent), 기억 지우기(DELETE /api/memories/{id}) API.
 */
class MemoryChangeApiTest extends MemoryApiDbTest {

    private static final String CONSENT_BODY = "{\"version\":\"test-v2\",\"privacy\":true,\"sensitive\":true}";
    private static final String OK = "{\"ok\":true}";
    private static final String WRONG_REQUEST = "{\"error\":\"요청 형식을 확인해 주세요.\"}";

    // ── 동의

    @Test
    void 필수_두_항목에_동의하면_동의와_이력이_남는다() {
        // given / when
        HttpResponse<String> response = post("/api/memory-consent", CONSENT_BODY);

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertBody(response, OK);
        assertThat(acceptedVersions(userId)).containsExactly(CONSENT_VERSION);
        assertThat(consentEvents(userId)).containsExactly("accepted");
    }

    @Test
    void 이미_동의한_회원이_다시_보내도_이력이_늘지_않는다() {
        // given
        post("/api/memory-consent", CONSENT_BODY);

        // when
        HttpResponse<String> response = post("/api/memory-consent", CONSENT_BODY);

        // then
        assertBody(response, OK);
        assertThat(consentEvents(userId)).containsExactly("accepted");
    }

    @Test
    void 예전_버전에_동의한_회원은_새_버전으로_바뀐다() {
        // given
        insertConsent(userId, OLD_CONSENT_VERSION);

        // when
        HttpResponse<String> response = post("/api/memory-consent", CONSENT_BODY);

        // then
        assertBody(response, OK);
        assertThat(acceptedVersions(userId)).containsExactly(CONSENT_VERSION);
        assertThat(consentEvents(userId)).containsExactly("accepted");
    }

    @Test
    void 철회한_회원도_다시_동의할_수_있다() {
        // given
        post("/api/memory-consent", CONSENT_BODY);
        delete("/api/memory-consent");

        // when
        HttpResponse<String> response = post("/api/memory-consent", CONSENT_BODY);

        // then
        assertBody(response, OK);
        assertThat(acceptedVersions(userId)).containsExactly(CONSENT_VERSION);
        assertThat(consentEvents(userId)).containsExactlyInAnyOrder("accepted", "revoked", "accepted");
    }

    @Test
    void 예전_문구를_보고_동의하면_지금_버전을_알려_주고_저장하지_않는다() {
        // given
        String oldVersionBody = "{\"version\":\"test-v1\",\"privacy\":true,\"sensitive\":true}";

        // when
        HttpResponse<String> response = post("/api/memory-consent", oldVersionBody);

        // then
        assertThat(response.statusCode()).isEqualTo(409);
        assertBody(response, """
                {"error":"동의 내용이 바뀌었어요. 새로고침한 뒤 새 내용을 확인해 주세요.",
                 "code":"consent_version_changed","version":"test-v2"}""");
        assertThat(acceptedVersions(userId)).isEmpty();
    }

    @Test
    void 필수_항목이_하나라도_빠지면_동의를_받지_않는다() {
        // given
        List<String> incompleteBodies = List.of(
                "{\"version\":\"test-v2\",\"privacy\":true}",
                "{\"version\":\"test-v2\",\"privacy\":true,\"sensitive\":\"true\"}",
                "{\"privacy\":true,\"sensitive\":true}",
                "[]",
                "null");

        // when / then
        for (String body : incompleteBodies) {
            HttpResponse<String> response = post("/api/memory-consent", body);
            assertThat(response.statusCode()).as(body).isEqualTo(400);
            assertBody(response, "{\"error\":\"필수 동의 항목을 각각 확인해 주세요.\"}");
        }
        assertThat(acceptedVersions(userId)).isEmpty();
    }

    @Test
    void 본문에_다른_회원을_적어도_로그인한_회원의_동의만_저장한다() {
        // given
        String body = "{\"version\":\"test-v2\",\"privacy\":true,\"sensitive\":true,\"userId\":\"" + otherUserId + "\"}";

        // when
        post("/api/memory-consent", body);

        // then
        assertThat(acceptedVersions(userId)).containsExactly(CONSENT_VERSION);
        assertThat(acceptedVersions(otherUserId)).isEmpty();
    }

    @Test
    void 동의를_저장하지_못하면_503으로_답한다() {
        // given / when
        HttpResponse<String> response = postWhileTableIsMissing("privacy_consent_events", "/api/memory-consent", CONSENT_BODY);

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertBody(response, "{\"error\":\"동의를 저장하지 못했어요.\"}");
        assertThat(acceptedVersions(userId)).isEmpty();
    }

    // ── 기억 지우기

    @Test
    void 기억을_지우면_내용이_사라지고_목록에_나오지_않는다() {
        // given
        UUID memoryId = insertReadyMemory(userId, "산책을 좋아한다", NOW);
        UUID keptMemoryId = insertReadyMemory(userId, "고양이를 키운다", NOW);

        // when
        HttpResponse<String> response = forget(memoryId);

        // then
        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(response.body()).isEmpty();
        assertThat(memoryStatus(memoryId)).isEqualTo("deleted");
        assertThat(memoryStatus(keptMemoryId)).isEqualTo("ready");
    }

    @Test
    void 지운_기억이_합쳐져_들어간_기억도_함께_지운다() {
        // given: 첫 기억 → 둘째 기억 → 셋째 기억으로 차례로 합쳐짐
        UUID first = insertMemory(userId, "deleted", NOW);
        UUID second = insertMemory(userId, "deleted", NOW);
        UUID third = insertReadyMemory(userId, "합친 기억", NOW);
        insertMergeSource(first, second);
        insertMergeSource(second, third);

        // when
        HttpResponse<String> response = forget(first);

        // then
        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(memoryStatus(third)).isEqualTo("deleted");
    }

    @Test
    void 기억을_지우면_대화_요약을_비우고_진행_중이던_정리를_취소한다() {
        // given
        UUID memoryId = insertReadyMemory(userId, "산책을 좋아한다", NOW);
        insertContextState(userId, 3);
        insertOrganizeRun(userId);

        // when
        forget(memoryId);

        // then
        String state = ADMIN.sql("select summary || '/' || revision from public.chat_context_state where user_id = :u")
                .param("u", userId).query(String.class).single();
        assertThat(state).isEqualTo("/4");
        assertThat(countRows("context_worker_runs", userId)).isZero();
    }

    @Test
    void 다른_회원의_기억은_없는_기억으로_답하고_지우지_않는다() {
        // given
        UUID otherMemoryId = insertReadyMemory(otherUserId, "남의 기억", NOW);

        // when
        HttpResponse<String> response = forget(otherMemoryId);

        // then
        assertThat(response.statusCode()).isEqualTo(404);
        assertBody(response, "{\"error\":\"변경할 기억이 없어요.\"}");
        assertThat(memoryStatus(otherMemoryId)).isEqualTo("ready");
    }

    @Test
    void 기억_번호의_형식이_틀리면_400으로_답한다() {
        // given / when
        HttpResponse<String> response = delete("/api/memories/abc");

        // then
        assertThat(response.statusCode()).isEqualTo(400);
        assertBody(response, WRONG_REQUEST);
    }

    @Test
    void 기억을_지우지_못하면_503으로_답한다() {
        // given
        UUID memoryId = insertReadyMemory(userId, "산책을 좋아한다", NOW);

        // when
        HttpResponse<String> response = deleteWhileTableIsMissing("chat_context_state", "/api/memories/" + memoryId);

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertBody(response, "{\"error\":\"기억 설정을 바꾸지 못했어요.\"}");
        assertThat(memoryStatus(memoryId)).isEqualTo("ready");
    }

    // ── 동의 철회

    @Test
    void 동의를_철회하면_내_기억과_대화와_활동_기록이_모두_지워진다() {
        // given
        post("/api/memory-consent", CONSENT_BODY);
        insertEverything(userId);

        // when
        HttpResponse<String> response = delete("/api/memory-consent");

        // then
        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(response.body()).isEmpty();
        assertThat(acceptedVersions(userId)).isEmpty();
        assertThat(consentEvents(userId)).containsExactlyInAnyOrder("accepted", "revoked");
        assertThat(readyMemoryCount(userId)).isZero();
        for (String table : ERASED_TABLES) {
            assertThat(countRows(table, userId)).as(table).isZero();
        }
    }

    @Test
    void 동의를_철회해도_다른_회원의_기록은_그대로다() {
        // given
        insertConsent(userId, CONSENT_VERSION);
        insertConsent(otherUserId, CONSENT_VERSION);
        insertEverything(otherUserId);

        // when
        delete("/api/memory-consent");

        // then
        assertThat(acceptedVersions(otherUserId)).containsExactly(CONSENT_VERSION);
        assertThat(readyMemoryCount(otherUserId)).isEqualTo(1);
        for (String table : ERASED_TABLES) {
            assertThat(countRows(table, otherUserId)).as(table).isEqualTo(1);
        }
    }

    @Test
    void 이미_철회한_회원이_다시_철회해도_이력이_늘지_않는다() {
        // given
        post("/api/memory-consent", CONSENT_BODY);
        delete("/api/memory-consent");

        // when
        HttpResponse<String> response = delete("/api/memory-consent");

        // then
        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(consentEvents(userId)).containsExactlyInAnyOrder("accepted", "revoked");
    }

    // ── 공통

    @Test
    void 로그인하지_않으면_바꿀_수_없다() {
        // given / when
        HttpResponse<String> consent = postWithoutLogin("/api/memory-consent", CONSENT_BODY);
        HttpResponse<String> withdrawal = deleteWithoutLogin("/api/memory-consent");
        HttpResponse<String> memory = deleteWithoutLogin("/api/memories/" + UUID.randomUUID());

        // then
        assertThat(consent.statusCode()).isEqualTo(401);
        assertThat(withdrawal.statusCode()).isEqualTo(401);
        assertThat(memory.statusCode()).isEqualTo(401);
    }

    @Test
    void 본문이_1KB를_넘거나_JSON이_아니면_이유를_나눠서_알려_준다() {
        // given
        String longBody = "{\"version\":\"" + "a".repeat(1100) + "\"}";

        // when
        HttpResponse<String> tooLarge = post("/api/memory-consent", longBody);
        HttpResponse<String> broken = post("/api/memory-consent", "{not json");
        HttpResponse<String> notJson = postAs("/api/memory-consent", CONSENT_BODY, "text/plain");

        // then
        assertThat(tooLarge.statusCode()).isEqualTo(413);
        assertBody(tooLarge, "{\"error\":\"요청이 너무 커요.\"}");
        assertThat(broken.statusCode()).isEqualTo(400);
        assertBody(broken, "{\"error\":\"요청 내용을 확인해 주세요.\"}");
        assertThat(notJson.statusCode()).isEqualTo(415);
        assertBody(notJson, "{\"error\":\"JSON 형식이 필요해요.\"}");
    }

    private static final List<String> ERASED_TABLES = List.of(
            "conversation_batches", "conversation_messages", "activity_days", "activity_choices", "practice_events",
            "chat_context_state", "chat_context_sources", "context_worker_runs", "conversation_preferences");

    private HttpResponse<String> forget(UUID memoryId) {
        return delete("/api/memories/" + memoryId);
    }

    /** 철회하면 지워야 하는 표마다 한 줄씩 */
    private void insertEverything(UUID owner) {
        insertReadyMemory(owner, "산책을 좋아한다", NOW);
        insertMessage(owner, "user", "안녕", NOW);
        insertContextState(owner, 1);
        insertOrganizeRun(owner);
        ADMIN.sql("""
                insert into public.chat_context_sources (user_id, batch_id)
                select user_id, id from public.conversation_batches where user_id = :u""").param("u", owner).update();
        ADMIN.sql("insert into public.activity_days (user_id, day) values (:u, current_date)").param("u", owner).update();
        ADMIN.sql("insert into public.activity_choices (user_id, kind, day) values (:u, 'mine', current_date)")
                .param("u", owner).update();
        ADMIN.sql("""
                insert into public.practice_events (user_id, day, practice_id, action)
                values (:u, current_date, 'walk', 'done')""").param("u", owner).update();
        ADMIN.sql("""
                insert into public.conversation_preferences (user_id, preference, bucket, source_id, source_batch, source_at)
                values (:u, 'support', '-infinity', gen_random_uuid(), gen_random_uuid(), now())""")
                .param("u", owner).update();
    }

    private void insertContextState(UUID owner, int revision) {
        String summary = "a".repeat(40);
        ADMIN.sql("""
                insert into public.chat_context_state (user_id, summary, revision, summary_key_version)
                values (:u, :s, :r, 1)""").param("u", owner).param("s", summary).param("r", revision).update();
    }

    private void insertOrganizeRun(UUID owner) {
        ADMIN.sql("insert into public.context_worker_runs (user_id, token_hash) values (:u, :t)")
                .param("u", owner).param("t", UUID.randomUUID().toString()).update();
    }

    private void insertMergeSource(UUID source, UUID target) {
        ADMIN.sql("insert into public.memory_merge_sources (source_id, target_id) values (:s, :t)")
                .param("s", source).param("t", target).update();
    }

    private List<String> acceptedVersions(UUID owner) {
        return ADMIN.sql("select version from public.privacy_consents where user_id = :u and revoked_at is null")
                .param("u", owner).query(String.class).list();
    }

    private List<String> consentEvents(UUID owner) {
        return ADMIN.sql("select event_type from public.privacy_consent_events where user_id = :u")
                .param("u", owner).query(String.class).list();
    }

    private String memoryStatus(UUID memoryId) {
        return ADMIN.sql("select status from public.conversation_memories where id = :id")
                .param("id", memoryId).query(String.class).single();
    }

    private int readyMemoryCount(UUID owner) {
        return ADMIN.sql("select count(*) from public.conversation_memories where user_id = :u and status = 'ready'")
                .param("u", owner).query(Integer.class).single();
    }

    private int countRows(String table, UUID owner) {
        return ADMIN.sql("select count(*) from public." + table + " where user_id = :u")
                .param("u", owner).query(Integer.class).single();
    }
}
