package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ur.here.common.ai.FakeAiReplies;

/**
 * 음성 모델이 위임(delegation)한 답을 만드는 API(POST /api/live/delegate). 응답은 이관 전 Next와 같아야 한다.
 */
class LiveDelegateApiTest extends AiApiDbTest {

    private static final String PATH = "/api/live/delegate";
    private static final String CALL_HEADER = "x-here-voice-call";
    private static final String TALK = talk("오늘 산책하고 왔어");

    private UUID callId;

    @BeforeEach
    void startCall() {
        callId = insertActiveCall(userId, NOW.minusSeconds(60), NOW.plusSeconds(240));
        AI.replyTo("/embeddings", 200, FakeAiReplies.embedding(FakeAiReplies.vector(1, 0)));
        AI.reply(200, FakeAiReplies.completed("{\"tone_guidance\":\"\",\"evidence\":\"\",\"follow_up_questions\":[]}"));
    }

    @Test
    void 통화_중에_맡긴_답을_받는다() {
        // given
        AI.reply(200, FakeAiReplies.completed("어디까지 걸었어?"));

        // when
        HttpResponse<String> response = postInCall(callId, TALK);

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertBody(response, "{\"reply\":\"어디까지 걸었어?\",\"crisis\":false,\"suggest\":false}");
    }

    @Test
    void 출처를_달라고_하면_웹에서_확인한_출처를_함께_준다() {
        // given
        AI.reply(200, FakeAiReplies.searchRequested("서울 날씨"));
        AI.reply(200, FakeAiReplies.searched("서울은 맑아.",
                List.of(FakeAiReplies.citation("날씨", "https://weather.example.com/seoul"))));
        AI.reply(200, FakeAiReplies.completed("서울은 맑아."));

        // when
        HttpResponse<String> response = postInCall(callId, talk("오늘 서울 날씨 출처랑 같이 알려줘"));

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(JSON_MAPPER.readTree(response.body()).path("sources").toString())
                .isEqualTo("[{\"title\":\"날씨\",\"url\":\"https://weather.example.com/seoul\"}]");
    }

    @Test
    void 위기_표현이_있으면_위기라고_알려_준다() {
        // given
        AI.reply(200, FakeAiReplies.completed("지금 혼자 있어?"));

        // when
        HttpResponse<String> response = postInCall(callId, talk("죽고 싶어"));

        // then
        assertBody(response, "{\"reply\":\"지금 혼자 있어?\",\"crisis\":true,\"suggest\":false}");
    }

    @Test
    void 받은_답은_대화_기록에_저장하지_않는다() {
        // given
        AI.reply(200, FakeAiReplies.completed("어디까지 걸었어?"));

        // when
        postInCall(callId, TALK);

        // then
        long savedMessages = ADMIN.sql("select count(*) from public.conversation_messages").query(Long.class).single();
        assertThat(savedMessages).isZero();
    }

    @Test
    void 통화_번호가_없으면_먼저_연결하라고_답한다() {
        // when
        HttpResponse<String> response = post(PATH, TALK);

        // then
        assertThat(response.statusCode()).isEqualTo(409);
        assertBody(response, "{\"error\":\"음성 대화를 먼저 연결해 주세요.\",\"code\":\"voice_call_required\"}");
    }

    @Test
    void 다른_회원의_통화로는_답을_받을_수_없다() {
        // given
        UUID otherCallId = insertActiveCall(otherUserId, NOW.minusSeconds(60), NOW.plusSeconds(240));

        // when
        HttpResponse<String> response = postInCall(otherCallId, TALK);

        // then
        assertThat(response.statusCode()).isEqualTo(409);
        assertBody(response, "{\"error\":\"음성 대화가 종료됐어요.\",\"code\":\"voice_call_ended\"}");
        assertThat(AI.received()).isEmpty();
    }

    @Test
    void 대화_형식이_틀리면_400으로_답한다() {
        // when
        HttpResponse<String> response = postInCall(callId, "{\"messages\":[]}");

        // then
        assertThat(response.statusCode()).isEqualTo(400);
        assertBody(response, "{\"error\":\"메시지 형식을 확인해 주세요.\",\"crisis\":false,\"suggest\":false}");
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

    private static String talk(String text) {
        return "{\"messages\":[{\"role\":\"user\",\"content\":\"" + text + "\"}]}";
    }
}
