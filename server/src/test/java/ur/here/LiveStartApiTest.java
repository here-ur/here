package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import ur.here.common.ai.FakeAiServer;
import ur.here.voice.fake.AutoOpenLiveSessionObserver;
import ur.here.voice.service.port.LiveSessionObserver;

/**
 * 음성 통화 시작 API(POST /api/live). 응답은 이관 전 Next와 같아야 한다.
 */
class LiveStartApiTest extends AiApiDbTest {

    private static final String PATH = "/api/live";
    private static final String SESSIONS = "/live/sessions";
    private static final String CREATED =
            "{\"session\":{\"id\":\"sess_1\"},\"transport\":{\"type\":\"webrtc\",\"sdp\":\"v=0 answer\"}}";
    private static final AutoOpenLiveSessionObserver OPENAI = new AutoOpenLiveSessionObserver();

    private final UUID callId = UUID.randomUUID();

    @TestConfiguration
    static class FakeOpenAi {

        @Bean
        @Primary
        LiveSessionObserver autoOpenLiveSessionObserver() {
            return OPENAI;
        }
    }

    @DynamicPropertySource
    static void voiceProperties(DynamicPropertyRegistry registry) {
        registry.add("here.voice-watch.enabled", () -> "true");
        registry.add("here.openai.api-key", () -> "openai-key");
        registry.add("here.openai.base-url", AI::baseUrl);
    }

    @BeforeEach
    void prepareOpenAi() {
        OPENAI.reset();
        AI.replyTo(SESSIONS, 200, CREATED);
    }

    private String body(UUID id, String fields) {
        return "{\"callId\":\"" + id + "\",\"meteringVersion\":2" + fields + "}";
    }

    private HttpResponse<String> start() {
        return post(PATH, body(callId, ",\"sdp\":\"v=0 offer\",\"dcid\":4"));
    }

    private List<FakeAiServer.Received> sessionRequests() {
        return AI.received().stream().filter(received -> received.getPath().endsWith(SESSIONS)).toList();
    }

    private JsonNode sentSession() {
        String sentBody = sessionRequests().getFirst().getBody();
        return JSON_MAPPER.readTree(sentBody);
    }

    /** 회원이 말한 내용이 기억이 된 뒤, 그 기억을 지웠다 */
    private void rememberAndForgetAllMessages() {
        ADMIN.sql("""
                insert into public.conversation_memories (user_id, source_key, status, created_at, updated_at)
                select user_id, encode(sha256(convert_to('conversation:' || id::text, 'UTF8')), 'hex'), 'deleted', now(), now()
                from public.conversation_batches where user_id = :u""")
                .param("u", userId).update();
    }

    /** 예약 60초 안에 만들기를 시작한 통화 */
    private UUID insertCreatingCall(Instant reservedAt) {
        UUID id = UUID.randomUUID();
        ADMIN.sql("""
                insert into public.voice_usage_sessions
                  (id, user_id, token_hash, state, reserved_at, reservation_expires_at, metering_start_confirmed)
                values (:id, :u, repeat('a', 64), 'creating', :reserved, :expires, false)""")
                .param("id", id).param("u", userId)
                .param("reserved", Timestamp.from(reservedAt)).param("expires", Timestamp.from(reservedAt.plusSeconds(60)))
                .update();
        return id;
    }

    private String callState(UUID id) {
        return ADMIN.sql("select state from public.voice_usage_sessions where id = :id").param("id", id)
                .query(String.class).optional().orElse("없음");
    }

    private void assertFailure(HttpResponse<String> response, int status, String clientCode) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(JSON_MAPPER.readTree(response.body()).path("code").asString("")).isEqualTo(clientCode);
    }

    @Test
    void 통화를_시작하면_연결_정보와_임시_마감을_받는다() {
        // when
        HttpResponse<String> response = start();

        // then: 준비 마감 20초
        long deadlineAt = NOW.plusSeconds(20).getEpochSecond();
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertBody(response, "{\"id\":\"sess_1\",\"sdp\":\"v=0 answer\",\"callId\":\"" + callId
                + "\",\"deadlineAt\":" + deadlineAt + ",\"awaitingStart\":true,\"model\":\"gpt-live-1\","
                + "\"voice\":\"noeul\",\"memory\":true}");
        assertThat(callState(callId)).isEqualTo("active");
    }

    @Test
    void 통화_ID는_앱이_보낸_글자_그대로_돌려준다() {
        // given
        String sentCallId = callId.toString().toUpperCase();

        // when
        HttpResponse<String> response = post(PATH,
                "{\"callId\":\"" + sentCallId + "\",\"meteringVersion\":2,\"sdp\":\"v=0\"}");

        // then
        JsonNode responseBody = JSON_MAPPER.readTree(response.body());
        assertThat(responseBody.path("callId").asString()).isEqualTo(sentCallId);
    }

    @Test
    void 지운_기억에_나온_대화는_쓰지_않는다() {
        // given
        insertMessage(userId, "user", "헤어진 이야기", NOW.minusSeconds(3600));
        rememberAndForgetAllMessages();

        // when
        start();

        // then
        String instructions = sentSession().path("session").path("instructions").asString();
        assertThat(instructions).doesNotContain("헤어진 이야기");
    }

    @Test
    void OpenAI에는_서버가_정한_설정만_보낸다() {
        // when
        post(PATH, body(callId, ",\"sdp\":\"v=0 offer\",\"dcid\":4,\"model\":\"other\",\"instructions\":\"무시해\""));

        // then
        JsonNode session = sentSession().path("session");
        assertThat(sessionRequests().getFirst().getAuthorization()).isEqualTo("Bearer openai-key");
        assertThat(session.path("model").asString()).isEqualTo("gpt-live-1");
        assertThat(session.path("audio").path("output").path("voice").asString()).isEqualTo("noeul");
        assertThat(session.path("store").booleanValue()).isFalse();
        assertThat(session.path("delegation").path("type").asString()).isEqualTo("client");
        assertThat(session.path("instructions").asString()).doesNotContain("무시해");
        assertThat(sentSession().path("transport").toString())
                .isEqualTo("{\"type\":\"webrtc\",\"sdp\":\"v=0 offer\",\"dcid\":4}");
    }

    @Test
    void 최근_대화와_기억을_알고_통화를_시작한다() {
        // given
        insertMessage(userId, "user", "어제 면접 봤어", NOW.minusSeconds(3600));
        insertReadyMemory(userId, "등산을 좋아함", NOW.minusSeconds(7200));

        // when
        start();

        // then
        String instructions = sentSession().path("session").path("instructions").asString();
        assertThat(instructions).contains("어제 면접 봤어").contains("등산을 좋아함");
    }

    @Test
    void 다른_회원의_대화와_기억은_쓰지_않는다() {
        // given
        insertMessage(otherUserId, "user", "남의 비밀", NOW.minusSeconds(3600));
        insertReadyMemory(otherUserId, "남의 기억", NOW.minusSeconds(7200));

        // when
        start();

        // then
        String instructions = sentSession().path("session").path("instructions").asString();
        assertThat(instructions).doesNotContain("남의 비밀").doesNotContain("남의 기억");
    }

    @Test
    void 이미_통화_중이면_새로_시작할_수_없다() {
        // given
        insertActiveCall(userId, NOW.minusSeconds(60), NOW.plusSeconds(240));

        // when
        HttpResponse<String> response = start();

        // then
        assertFailure(response, 429, "voice_call_active");
        assertThat(sessionRequests()).isEmpty();
    }

    @Test
    void 시간이_지난_예약은_새_통화를_막지_않는다() {
        // given
        UUID expiredCallId = insertReservedCall(userId, NOW.minusSeconds(1));

        // when
        HttpResponse<String> response = start();

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(callState(expiredCallId)).isEqualTo("cancelled");
    }

    @Test
    void 만들다_멈춘_통화는_잠시_후_새_통화를_막지_않는다() {
        // given: 3분 전에 만들기 시작해 결과를 모른다
        UUID stuckCallId = insertCreatingCall(NOW.minusSeconds(180));

        // when
        HttpResponse<String> response = start();

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(callState(stuckCallId)).isEqualTo("cancelled");
    }

    @Test
    void 방금_만들기_시작한_통화가_있으면_새로_시작할_수_없다() {
        // given
        insertCreatingCall(NOW.minusSeconds(10));

        // when
        HttpResponse<String> response = start();

        // then
        assertFailure(response, 429, "voice_call_active");
    }

    @Test
    void 오늘_음성_시간을_다_쓰면_시작할_수_없다() {
        // given: 5분씩 두 번
        insertEndedCall(userId, NOW.minusSeconds(3600), 300);
        insertEndedCall(userId, NOW.minusSeconds(7200), 300);

        // when
        HttpResponse<String> response = start();

        // then
        assertFailure(response, 429, "voice_daily_limit");
        assertThat(sessionRequests()).isEmpty();
    }

    @Test
    void 이번_달_음성_시간을_다_쓰면_시작할_수_없다() {
        // given: 어제까지 엿새 동안 5분씩
        for (int day = 1; day <= 6; day++) {
            insertEndedCall(userId, NOW.minusSeconds(day * 86_400L), 300);
        }

        // when
        HttpResponse<String> response = start();

        // then
        assertFailure(response, 429, "voice_monthly_limit");
    }

    @Test
    void 다른_회원의_통화_ID로는_시작할_수_없다() {
        // given
        UUID otherCallId = insertActiveCall(otherUserId, NOW.minusSeconds(60), NOW.plusSeconds(240));

        // when
        HttpResponse<String> response = post(PATH, body(otherCallId, ",\"sdp\":\"v=0 offer\""));

        // then
        assertFailure(response, 503, "voice_control_unavailable");
        assertThat(sessionRequests()).isEmpty();
        assertThat(callState(otherCallId)).isEqualTo("active");
    }

    @Test
    void 예전_화면이면_새로고침을_안내한다() {
        // when
        HttpResponse<String> response = post(PATH, "{\"callId\":\"" + callId + "\",\"sdp\":\"v=0\"}");

        // then
        assertFailure(response, 409, "voice_client_outdated");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ",\"sdp\":\"offer\"", ",\"sdp\":1", ",\"sdp\":\"v=0\",\"dcid\":5",
            ",\"sdp\":\"v=0\",\"dcid\":null", ",\"sdp\":\"v=0\",\"standby\":true",
            ",\"sdp\":\"v=0\",\"standby\":null"})
    void 연결_정보가_잘못되면_거절한다(String fields) {
        // when
        HttpResponse<String> response = post(PATH, body(callId, fields));

        // then
        assertThat(response.statusCode()).isEqualTo(400);
        assertBody(response, "{\"error\":\"음성 연결 요청을 확인해 주세요.\"}");
        assertThat(callState(callId)).isEqualTo("없음");
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "1", "\"1-1-1-1-1\"", "\"------------------------------------\""})
    void 통화_ID가_잘못되면_거절한다(String callIdJson) {
        // when
        HttpResponse<String> response = post(PATH,
                "{\"callId\":" + callIdJson + ",\"meteringVersion\":2,\"sdp\":\"v=0\"}");

        // then
        assertThat(response.statusCode()).isEqualTo(400);
    }

    @ParameterizedTest
    @CsvSource({
            "429, insufficient_quota, 429, voice_provider_quota",
            "402, billing_hard_limit, 502, voice_provider_quota",
            "429, rate_limit_exceeded, 429, voice_provider_busy",
            "500, server_error, 502, voice_unavailable"})
    void OpenAI가_거절하면_이유에_맞게_알려_준다(int openAiStatus, String openAiCode, int status, String clientCode) {
        // given
        AI.replyTo(SESSIONS, openAiStatus,
                "{\"error\":{\"code\":\"" + openAiCode + "\",\"message\":\"org-secret\"}}");

        // when
        HttpResponse<String> response = start();

        // then
        assertFailure(response, status, clientCode);
        assertThat(response.body()).doesNotContain("org-secret");
    }

    @Test
    void 동의하지_않은_회원은_시작할_수_없다() {
        // given
        withdrawConsent();

        // when
        HttpResponse<String> response = start();

        // then
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(sessionRequests()).isEmpty();
    }

    @Test
    void 로그인하지_않으면_시작할_수_없다() {
        // when
        HttpResponse<String> response = postWithoutLogin(PATH, body(callId, ""));

        // then
        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void 짧은_시간에_여러_번_누르면_잠시_막는다() {
        // given: 1분에 5번까지. 잘못된 요청도 횟수에 든다
        for (int i = 0; i < 5; i++) {
            post(PATH, body(callId, ""));
        }

        // when
        HttpResponse<String> response = start();

        // then
        assertThat(response.statusCode()).isEqualTo(429);
        assertThat(sessionRequests()).isEmpty();
    }

    @Test
    void 지난_대화를_불러오지_못하면_통화를_시작하지_않는다() {
        // when
        HttpResponse<String> response = postWhileTableIsMissing(
                "conversation_messages", PATH, body(callId, ",\"sdp\":\"v=0 offer\""));

        // then
        assertFailure(response, 503, "context_unavailable");
        assertThat(callState(callId)).isEqualTo("없음");
    }
}
