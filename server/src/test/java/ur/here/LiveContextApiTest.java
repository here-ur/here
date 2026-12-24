package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import ur.here.common.ai.FakeAiReplies;

/**
 * 통화 중 맥락 API(POST /api/live/context). 응답은 이관 전 Next와 같아야 한다.
 */
class LiveContextApiTest extends AiApiDbTest {

    private static final String PATH = "/api/live/context";
    private static final String CALL_HEADER = "x-here-voice-call";
    private static final String TALK = "{\"messages\":[{\"role\":\"user\",\"content\":\"오늘 산책하고 왔어\"}]}";
    private static final String CALL_REQUIRED =
            "{\"error\":\"음성 대화를 먼저 연결해 주세요.\",\"code\":\"voice_call_required\"}";
    private static final String CALL_ENDED = "{\"error\":\"음성 대화가 종료됐어요.\",\"code\":\"voice_call_ended\"}";

    private UUID callId;

    @BeforeEach
    void startCall() {
        callId = insertActiveCall(userId, NOW.minusSeconds(60), NOW.plusSeconds(240));
        AI.replyTo("/embeddings", 200, FakeAiReplies.embedding(FakeAiReplies.vector(1, 0)));
        AI.reply(200, FakeAiReplies.completed("{\"tone_guidance\":\"\",\"evidence\":\"\",\"follow_up_questions\":[]}"));
    }

    @Test
    void 이번_말과_관련된_내_기억만_알려_준다() {
        // given
        saveMemory(userId, "강가 산책을 좋아한다", FakeAiReplies.vector(1, 0));
        saveMemory(otherUserId, "다른 회원의 기억", FakeAiReplies.vector(1, 0));

        // when
        HttpResponse<String> response = postInCall(callId, TALK);

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        JsonNode memories = contextOf(response).path("retrieved_memories");
        assertThat(memories).hasSize(1);
        assertThat(memories.get(0).path("summary").asString()).isEqualTo("강가 산책을 좋아한다");
    }

    @Test
    void 기억이_없어도_앱이_읽는_값은_모두_채워_준다() {
        // given: 저장된 기억이 없는 회원

        // when
        HttpResponse<String> response = postInCall(callId, TALK);

        // then
        JsonNode context = contextOf(response);
        assertThat(context.path("tone_guidance").isString()).isTrue();
        assertThat(context.path("chat_summary").isString()).isTrue();
        assertThat(context.path("retrieved_memories").isArray()).isTrue();
    }

    @Test
    void 통화_번호가_없으면_먼저_연결하라고_답한다() {
        // when
        HttpResponse<String> response = post(PATH, TALK);

        // then
        assertThat(response.statusCode()).isEqualTo(409);
        assertBody(response, CALL_REQUIRED);
    }

    @Test
    void 다른_회원의_통화로는_맥락을_받을_수_없다() {
        // given
        UUID otherCallId = insertActiveCall(otherUserId, NOW.minusSeconds(60), NOW.plusSeconds(240));

        // when
        HttpResponse<String> response = postInCall(otherCallId, TALK);

        // then
        assertThat(response.statusCode()).isEqualTo(409);
        assertBody(response, CALL_ENDED);
        assertThat(AI.received()).isEmpty();
    }

    @Test
    void 마감이_지난_통화는_끝난_통화로_답한다() {
        // given
        ADMIN.sql("delete from public.voice_usage_sessions").update();
        UUID expiredCallId = insertActiveCall(userId, NOW.minusSeconds(300), NOW);

        // when
        HttpResponse<String> response = postInCall(expiredCallId, TALK);

        // then
        assertThat(response.statusCode()).isEqualTo(409);
        assertBody(response, CALL_ENDED);
    }

    @Test
    void 통화를_확인하지_못하면_503으로_답한다() {
        // when
        HttpResponse<String> response = postWhileTableIsMissing(
                "voice_usage_sessions", PATH, TALK, CALL_HEADER, callId.toString());

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(JSON_MAPPER.readTree(response.body()).path("code").asString()).isEqualTo("voice_control_unavailable");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "대화",
            "{}",
            "{\"messages\":[]}",
            "{\"messages\":[{\"role\":\"assistant\",\"content\":\"안녕\"}]}",
            "{\"messages\":{}}",
            "{\"messages\":[{\"role\":\"user\",\"content\":1}]}",
            "{\"messages\":[{\"role\":\"user\",\"content\":\"안녕\"}],\"pendingPreferenceTurns\":{}}",
            "{\"messages\":[{\"role\":\"user\",\"content\":\"안녕\"}],\"pendingPreferenceTurns\":null}",
            "{\"messages\":[{\"role\":\"user\",\"content\":\"안녕\"}],\"pendingPreferenceTurns\":[1]}",
            "{\"messages\":[{\"role\":\"user\",\"content\":\"안녕\"}],\"pendingPreferenceTurns\":[{\"id\":\"1-1-1-1-1\",\"content\":\"가\",\"at\":1}]}",
            "{\"messages\":[{\"role\":\"user\",\"content\":\"안녕\"}],\"pendingPreferenceTurns\":[{\"id\":\"00000000-0000-4000-8000-000000000001\",\"content\":\"가\",\"at\":1.5}]}"
    })
    void 대화_형식이_틀리면_400으로_답한다(String body) {
        // when
        HttpResponse<String> response = postInCall(callId, body);

        // then
        assertThat(response.statusCode()).isEqualTo(400);
        assertBody(response, "{\"error\":\"invalid_messages\"}");
    }

    @Test
    void 기억을_읽지_못하면_503으로_답한다() {
        // when
        HttpResponse<String> response = postWhileTableIsMissing(
                "conversation_preferences", PATH, TALK, CALL_HEADER, callId.toString());

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertBody(response, "{\"error\":\"context_unavailable\"}");
    }

    @Test
    void 맥락을_모으는_사이_동의를_철회하면_기억을_내보내지_않는다() {
        // given
        saveMemory(userId, "강가 산책을 좋아한다", FakeAiReplies.vector(1, 0));
        AI.beforeReply(this::withdrawConsent);

        // when
        HttpResponse<String> response = postInCall(callId, TALK);

        // then
        assertThat(response.statusCode()).isNotEqualTo(200);
        assertThat(response.body()).doesNotContain("강가 산책");
    }

    @Test
    void 동의하지_않은_회원은_쓸_수_없다() {
        // given
        withdrawConsent();

        // when
        HttpResponse<String> response = postInCall(callId, TALK);

        // then
        assertThat(response.statusCode()).isEqualTo(403);
    }

    @Test
    void 로그인하지_않으면_쓸_수_없다() {
        // when
        HttpResponse<String> response = postWithoutLogin(PATH, TALK);

        // then
        assertThat(response.statusCode()).isEqualTo(401);
    }

    private HttpResponse<String> postInCall(UUID callId, String json) {
        return postWithHeader(PATH, json, CALL_HEADER, callId.toString());
    }

    private static JsonNode contextOf(HttpResponse<String> response) {
        return JSON_MAPPER.readTree(response.body()).path("context");
    }
}
