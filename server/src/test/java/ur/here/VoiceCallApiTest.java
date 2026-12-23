package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * 음성 통화 조회와 종료 요청 API(GET /api/live/status, GET /api/quota). 응답은 이관 전 Next와 같아야 한다.
 */
class VoiceCallApiTest extends ApiDbTest {

    /** 2026-12-17 00:00 (UTC) */
    private static final long NEXT_UTC_DAY = Instant.parse("2026-12-17T00:00:00Z").getEpochSecond();
    /** 한국의 내일 0시와 다음 달 1일 0시 */
    private static final long NEXT_KOREAN_DAY = Instant.parse("2026-12-16T15:00:00Z").getEpochSecond();
    private static final long NEXT_KOREAN_MONTH = Instant.parse("2026-12-31T15:00:00Z").getEpochSecond();

    @Test
    void 진행_중인_내_통화의_시작_여부와_마감_시각을_알려_준다() {
        // given
        Instant deadline = NOW.plusSeconds(240);
        UUID callId = insertActiveCall(userId, NOW.minusSeconds(60), deadline);

        // when
        HttpResponse<String> response = get("/api/live/status?callId=" + callId);

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertBody(response, "{\"started\":true,\"closed\":false,\"deadline_at\":"
                + deadline.getEpochSecond() + ".000000,\"server_now\":" + NOW.getEpochSecond() + ".000000}");
    }

    @Test
    void 아직_연결되지_않은_통화는_마감_시각이_null이다() {
        // given
        UUID callId = insertReservedCall(userId, NOW.plusSeconds(20));

        // when
        HttpResponse<String> response = get("/api/live/status?callId=" + callId);

        // then
        assertBody(response, "{\"started\":false,\"closed\":false,\"deadline_at\":null,\"server_now\":"
                + NOW.getEpochSecond() + ".000000}");
    }

    @Test
    void 끊어_달라고_요청한_통화는_끝난_통화로_알려_준다() {
        // given
        UUID callId = insertActiveCall(userId, NOW.minusSeconds(60), NOW.plusSeconds(240));
        ADMIN.sql("update public.voice_usage_sessions set state = 'closing', close_requested_at = :at where id = :id")
                .param("at", Timestamp.from(NOW)).param("id", callId).update();

        // when
        HttpResponse<String> response = get("/api/live/status?callId=" + callId);

        // then
        assertThat(response.body()).contains("\"closed\":true");
    }

    @Test
    void 다른_회원의_통화는_없는_통화로_답한다() {
        // given
        UUID otherCallId = insertActiveCall(otherUserId, NOW.minusSeconds(60), NOW.plusSeconds(240));

        // when
        HttpResponse<String> response = get("/api/live/status?callId=" + otherCallId);

        // then
        assertThat(response.statusCode()).isEqualTo(404);
        assertBody(response, "{\"error\":\"voice_call_not_found\"}");
    }

    @Test
    void 통화_번호가_없거나_형식이_틀리면_400으로_답한다() {
        // given / when
        HttpResponse<String> missing = get("/api/live/status");
        HttpResponse<String> malformed = get("/api/live/status?callId=abc");

        // then
        assertThat(missing.statusCode()).isEqualTo(400);
        assertThat(malformed.statusCode()).isEqualTo(400);
        assertBody(malformed, "{\"error\":\"invalid_call\"}");
    }

    @Test
    void 통화_상태를_읽지_못하면_503으로_답한다() {
        // given / when
        HttpResponse<String> response = getWhileTableIsMissing("voice_usage_sessions", "/api/live/status?callId=" + UUID.randomUUID());

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertBody(response, "{\"error\":\"voice_status_unavailable\"}");
    }

    @Test
    void 오늘과_이번_달에_쓴_음성_시간을_알려_준다() {
        // given: 어제 120초, 오늘 90초
        insertEndedCall(userId, NOW.minusSeconds(86_400), 120);
        insertEndedCall(userId, NOW.minusSeconds(3_600), 90);

        // when
        HttpResponse<String> response = get("/api/quota");

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertBody(response, "{\"chat\":{\"limit\":null,\"used\":0},"
                + "\"realtime\":{\"limit\":2147483647,\"used\":0},"
                + "\"reset_at\":" + NEXT_UTC_DAY + ","
                + "\"voice\":{\"call_limit_seconds\":300,\"active_call\":false,"
                + "\"day\":{\"limit_seconds\":600,\"used_seconds\":90.0,\"reset_at\":" + NEXT_KOREAN_DAY + "},"
                + "\"month\":{\"limit_seconds\":1800,\"used_seconds\":210.0,\"reset_at\":" + NEXT_KOREAN_MONTH + "}}}");
    }

    @Test
    void 통화_중이면_통화_중이라고_알려_준다() {
        // given
        insertActiveCall(userId, NOW.minusSeconds(60), NOW.plusSeconds(240));

        // when
        HttpResponse<String> response = get("/api/quota");

        // then
        assertThat(response.body()).contains("\"active_call\":true");
    }

    @Test
    void 다른_회원이_쓴_시간과_통화는_내_남은_시간에_넣지_않는다() {
        // given
        insertEndedCall(otherUserId, NOW.minusSeconds(3_600), 90);
        insertActiveCall(otherUserId, NOW.minusSeconds(60), NOW.plusSeconds(240));

        // when
        HttpResponse<String> response = get("/api/quota");

        // then
        JsonNode voice = JSON_MAPPER.readTree(response.body()).get("voice");
        assertThat(voice.get("active_call").asBoolean()).isFalse();
        assertThat(voice.get("day").get("used_seconds").asDouble()).isZero();
        assertThat(voice.get("month").get("used_seconds").asDouble()).isZero();
    }

    @Test
    void 사용_시간을_읽지_못하면_503으로_답한다() {
        // given / when
        HttpResponse<String> response = getWhileTableIsMissing("voice_usage_sessions", "/api/quota");

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertBody(response, "{\"error\":\"남은 대화량을 확인하지 못했어요.\"}");
    }

    @Test
    void 로그인하지_않으면_조회할_수_없다() {
        // given / when / then
        assertThat(getWithoutLogin("/api/live/status?callId=" + UUID.randomUUID()).statusCode()).isEqualTo(401);
        assertThat(getWithoutLogin("/api/quota").statusCode()).isEqualTo(401);
    }

    // ── 통화 종료 요청

    @Test
    void 진행_중인_내_통화를_끝내면_종료를_요청한_상태가_된다() {
        // given
        UUID callId = insertActiveCall(userId, NOW.minusSeconds(60), NOW.plusSeconds(240));

        // when
        HttpResponse<String> response = close(callId);

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertBody(response, "{\"requested\":true}");
        assertThat(callState(callId)).isEqualTo("closing");
    }

    @Test
    void 연결하기_전에_끝내면_맡아_둔_자리를_바로_놓는다() {
        // given
        UUID callId = insertReservedCall(userId, NOW.plusSeconds(30));

        // when
        HttpResponse<String> response = close(callId);

        // then
        assertBody(response, "{\"requested\":true}");
        assertThat(callState(callId)).isEqualTo("cancelled");
    }

    @Test
    void 다른_회원의_통화는_끝낼_통화가_없다고_답하고_그대로_둔다() {
        // given
        UUID otherCallId = insertActiveCall(otherUserId, NOW.minusSeconds(60), NOW.plusSeconds(240));

        // when
        HttpResponse<String> response = close(otherCallId);

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertBody(response, "{\"requested\":false}");
        assertThat(callState(otherCallId)).isEqualTo("active");
    }

    @Test
    void 끝낼_통화_번호가_틀리면_400으로_답한다() {
        // given / when
        HttpResponse<String> missing = post("/api/live/close", "{}");
        HttpResponse<String> wrong = post("/api/live/close", "{\"callId\":\"abc\"}");

        // then
        assertThat(missing.statusCode()).isEqualTo(400);
        assertBody(missing, "{\"error\":\"invalid_call\"}");
        assertThat(wrong.statusCode()).isEqualTo(400);
    }

    @Test
    void 종료_요청을_처리하지_못하면_본문이_깨졌을_때도_503으로_답한다() {
        // given
        String body = "{\"callId\":\"" + UUID.randomUUID() + "\"}";

        // when
        HttpResponse<String> broken = post("/api/live/close", "{not json");
        HttpResponse<String> nullBody = post("/api/live/close", "null");
        HttpResponse<String> dbFailure = postWhileTableIsMissing("voice_usage_sessions", "/api/live/close", body);

        // then
        for (HttpResponse<String> response : List.of(broken, nullBody, dbFailure)) {
            assertThat(response.statusCode()).isEqualTo(503);
            assertBody(response, "{\"error\":\"voice_close_unavailable\"}");
        }
    }

    @Test
    void 로그인하지_않으면_통화를_끝낼_수_없다() {
        // given / when
        HttpResponse<String> response = postWithoutLogin("/api/live/close", "{}");

        // then
        assertThat(response.statusCode()).isEqualTo(401);
    }

    private HttpResponse<String> close(UUID callId) {
        return post("/api/live/close", "{\"callId\":\"" + callId + "\"}");
    }

    private String callState(UUID callId) {
        return ADMIN.sql("select state from public.voice_usage_sessions where id = :id")
                .param("id", callId).query(String.class).single();
    }

    private UUID insertActiveCall(UUID owner, Instant startedAt, Instant deadlineAt) {
        return insertCall(owner, "active", startedAt, deadlineAt, null);
    }

    private void insertEndedCall(UUID owner, Instant startedAt, int seconds) {
        Instant endedAt = startedAt.plusSeconds(seconds);
        insertCall(owner, "closed", startedAt, endedAt, endedAt);
    }

    private UUID insertCall(UUID owner, String state, Instant startedAt, Instant deadlineAt, Instant endedAt) {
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

    /** 자리만 맡고 아직 연결하지 않은 통화 */
    private UUID insertReservedCall(UUID owner, Instant expiresAt) {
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
