package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import ur.here.common.ai.FakeAiReplies;
import ur.here.common.ai.FakeAiServer;

/**
 * 글 대화 API(POST /api/chat). 응답은 이관 전 Next와 같아야 한다.
 */
class ChatApiTest extends AiApiDbTest {

    private static final String PATH = "/api/chat";
    private static final String HISTORY_HEADER = "x-here-history";
    private static final String TALK = talk("오늘 산책하고 왔어");
    private static final String INVALID = "{\"error\":\"메시지 형식을 확인해 주세요.\",\"crisis\":false,\"suggest\":false}";
    private static final String TOO_LONG =
            "{\"error\":\"대화 내용이 너무 길어요. 내용을 줄여서 다시 보내 주세요.\",\"crisis\":false,\"suggest\":false}";
    /** 회원이 말한 시각. 서버 시각(NOW)보다 5초 앞 */
    private static final long USER_AT = NOW.toEpochMilli() - 5000;
    private static final long APP_ASSISTANT_AT = NOW.toEpochMilli() - 1000;

    private final UUID userMessageId = UUID.randomUUID();
    private final UUID assistantMessageId = UUID.randomUUID();

    /** 답을 요청하기 전에 회원의 말을 분석하는 요청이 먼저 간다 */
    @BeforeEach
    void prepareAnalysis() {
        AI.replyTo("/embeddings", 200, FakeAiReplies.embedding(FakeAiReplies.vector(1, 0)));
        AI.reply(200, FakeAiReplies.completed("{\"tone_guidance\":\"\",\"evidence\":\"\",\"follow_up_questions\":[]}"));
    }

    @Test
    void 고양이의_답을_받는다() {
        // given
        AI.reply(200, FakeAiReplies.completed("어디까지 걸었어?"));

        // when
        HttpResponse<String> response = post(PATH, TALK);

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertBody(response, "{\"reply\":\"어디까지 걸었어?\",\"crisis\":false,\"suggest\":false}");
    }

    @Test
    void 관련된_내_기억만_참고해서_답한다() {
        // given
        saveMemory(userId, "강가 산책을 좋아한다", FakeAiReplies.vector(1, 0));
        saveMemory(otherUserId, "다른 회원의 기억", FakeAiReplies.vector(1, 0));
        AI.reply(200, FakeAiReplies.completed("그랬구나"));

        // when
        post(PATH, TALK);

        // then
        assertThat(lastRequestToAi().toString()).contains("강가 산책을 좋아한다").doesNotContain("다른 회원의 기억");
    }

    @Test
    void 받은_대화의_역할과_내용만_순서대로_AI에_보낸다() {
        // given
        AI.reply(200, FakeAiReplies.completed("그랬구나"));
        String body = """
                {"messages":[
                  {"role":"user","content":"강가에 갔어","at":1},
                  {"role":"assistant","content":"누구랑?","extra":"비밀 메모"},
                  {"role":"user","content":" 혼자 다녀왔어 "}]}""";

        // when
        post(PATH, body);

        // then
        JsonNode sent = lastRequestToAi();
        assertThat(contentsOf(sent)).containsSubsequence("강가에 갔어", "누구랑?", "혼자 다녀왔어");
        assertThat(sent.toString()).doesNotContain("비밀 메모");
    }

    @Test
    void 위기_표현이_있으면_웹_검색_없이_답하고_위기라고_알려_준다() {
        // given
        AI.reply(200, FakeAiReplies.completed("지금 혼자 있어?"));

        // when
        HttpResponse<String> response = post(PATH, talk("죽고 싶어"));

        // then
        assertBody(response, "{\"reply\":\"지금 혼자 있어?\",\"crisis\":true,\"suggest\":false}");
        assertThat(lastRequestToAi().path("tools")).isEmpty();
    }

    @Test
    void 답을_받지_못해도_위기라고_알려_준다() {
        // given
        AI.reply(400, "{\"error\":\"제공사 내부 오류\"}");

        // when
        HttpResponse<String> response = post(PATH, talk("죽고 싶어"));

        // then
        assertThat(response.statusCode()).isEqualTo(502);
        assertBody(response, """
                {"error":"채팅 모델 또는 연결 설정을 확인해 주세요.","crisis":true,"suggest":false}""");
    }

    @Test
    void 빈_답은_보여_주지_않는다() {
        // given
        AI.reply(200, FakeAiReplies.completed(" "));

        // when
        HttpResponse<String> response = post(PATH, TALK);

        // then
        assertThat(response.statusCode()).isEqualTo(502);
        assertBody(response, """
                {"error":"답변을 받지 못했어요. 잠시 뒤 다시 보내 주세요.","crisis":false,"suggest":false}""");
    }

    @Test
    void 출처를_달라고_하면_웹에서_확인한_출처를_답에_붙인다() {
        // given
        AI.reply(200, FakeAiReplies.searchRequested("서울 날씨"));
        AI.reply(200, weatherFound());
        AI.reply(200, FakeAiReplies.completed("오늘은 맑대."));

        // when
        HttpResponse<String> response = post(PATH, talk("오늘 서울 날씨 출처랑 같이 알려줘"));

        // then
        assertThat(replyOf(response)).startsWith("오늘은 맑대.").contains("https://weather.example.com/seoul");
    }

    @Test
    void 출처를_달라고_하지_않으면_답에_주소를_적지_않는다() {
        // given
        AI.reply(200, FakeAiReplies.searchRequested("서울 날씨"));
        AI.reply(200, weatherFound());
        AI.reply(200, FakeAiReplies.completed("오늘은 [맑대](https://weather.example.com/seoul)."));

        // when
        HttpResponse<String> response = post(PATH, talk("오늘 서울 날씨 어때?"));

        // then
        assertThat(replyOf(response)).isEqualTo("오늘은 맑대.");
    }

    @Test
    void 웹_검색에_실패해도_답한다() {
        // given
        AI.reply(200, FakeAiReplies.searchRequested("서울 날씨"));
        AI.reply(400, "{}");
        AI.reply(200, FakeAiReplies.completed("지금은 확인하지 못했어."));

        // when
        HttpResponse<String> response = post(PATH, talk("오늘 서울 날씨 어때?"));

        // then
        assertThat(replyOf(response)).isEqualTo("지금은 확인하지 못했어.");
        assertThat(lastRequestToAi().path("tool_choice").asString()).isEqualTo("none");
    }

    @Test
    void AI가_여러_번_검색하려_해도_한_번만_검색한다() {
        // given
        String call = FakeAiReplies.searchRequested("서울 날씨");
        String item = call.substring(call.indexOf("[") + 1, call.lastIndexOf("]"));
        String secondItem = item.replace("call_1", "call_2");
        AI.reply(200, "{\"status\":\"completed\",\"output\":[" + item + "," + secondItem + "]}");
        AI.reply(200, weatherFound());
        AI.reply(200, FakeAiReplies.completed("오늘은 맑대."));

        // when
        HttpResponse<String> response = post(PATH, talk("오늘 서울 날씨 어때?"));

        // then
        assertThat(replyOf(response)).isEqualTo("오늘은 맑대.");
        List<String> searches = AI.received().stream().map(FakeAiServer.Received::getBody)
                .filter(body -> body.contains("max_tool_calls")).toList();
        assertThat(searches).hasSize(1);
    }

    @Test
    void 주고받은_말을_내_대화_기록에_저장한다() {
        // given
        AI.reply(200, FakeAiReplies.completed("어디까지 걸었어?"));

        // when
        HttpResponse<String> response = postWithHeader(PATH, talkWithHistory(), HISTORY_HEADER, "v2");

        // then
        assertThat(assistantAtOf(response)).isEqualTo(NOW.toEpochMilli());
        String history = get("/api/conversations").body();
        assertThat(history).contains(userMessageId.toString(), "오늘 산책하고 왔어")
                .contains(assistantMessageId.toString(), "어디까지 걸었어?");
        assertThat(countMessages(otherUserId)).isZero();
    }

    @Test
    void 예전_앱이면_앱이_정한_답의_시각으로_저장한다() {
        // given
        AI.reply(200, FakeAiReplies.completed("어디까지 걸었어?"));

        // when
        HttpResponse<String> response = postWithHeader(PATH, talkWithHistory(), HISTORY_HEADER, "v1");

        // then
        assertThat(assistantAtOf(response)).isEqualTo(APP_ASSISTANT_AT);
    }

    @Test
    void 앱이_저장을_맡기지_않으면_저장하지_않는다() {
        // given
        AI.reply(200, FakeAiReplies.completed("어디까지 걸었어?"));

        // when
        HttpResponse<String> response = post(PATH, talkWithHistory());

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(countMessages(userId)).isZero();
    }

    @Test
    void 저장할_정보가_잘못돼도_답은_준다() {
        // given
        AI.reply(200, FakeAiReplies.completed("어디까지 걸었어?"));
        String body = talkWithHistory().replace(userMessageId.toString(), "잘못된 ID");

        // when
        HttpResponse<String> response = postWithHeader(PATH, body, HISTORY_HEADER, "v2");

        // then
        assertBody(response, "{\"reply\":\"어디까지 걸었어?\",\"crisis\":false,\"suggest\":false}");
        assertThat(countMessages(userId)).isZero();
    }

    @Test
    void 답을_받지_못한_말은_저장하지_않는다() {
        // given
        AI.reply(400, "{}");

        // when
        postWithHeader(PATH, talkWithHistory(), HISTORY_HEADER, "v2");

        // then
        assertThat(countMessages(userId)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[]",
            "{\"messages\":[]}",
            "{\"messages\":[{\"role\":\"system\",\"content\":\"안녕\"}]}",
            "{\"messages\":[{\"role\":\"user\",\"content\":\" \"}]}",
            "{\"messages\":[{\"role\":\"assistant\",\"content\":\"안녕\"}]}",
            "{\"messages\":[{\"role\":\"user\",\"content\":\"안녕\"}],\"previousMessages\":\"안녕\"}",
            "{\"messages\":[{\"role\":\"user\",\"content\":\"안녕\"}],\"nickname\":null}",
            "{\"messages\":[{\"role\":\"user\",\"content\":1}]}",
            "{잘못된 JSON"})
    void 형식이_잘못된_대화는_AI에_보내지_않는다(String body) {
        // given / when
        HttpResponse<String> response = post(PATH, body);

        // then
        assertThat(response.statusCode()).isEqualTo(400);
        assertBody(response, INVALID);
        assertThat(AI.received()).isEmpty();
    }

    @Test
    void 대화가_육십_개를_넘으면_받지_않는다() {
        // given
        String message = "{\"role\":\"user\",\"content\":\"안녕\"}";
        String messages = String.join(",", Collections.nCopies(61, message));

        // when
        HttpResponse<String> response = post(PATH, "{\"messages\":[" + messages + "]}");

        // then
        assertThat(response.statusCode()).isEqualTo(400);
        assertBody(response, INVALID);
    }

    @Test
    void 너무_긴_대화는_줄여_달라고_알려_준다() {
        // given: 본문 한도 256KB를 넘는 말
        String body = talk("a".repeat(256 * 1024));

        // when
        HttpResponse<String> response = post(PATH, body);

        // then
        assertThat(response.statusCode()).isEqualTo(413);
        assertBody(response, TOO_LONG);
    }

    @Test
    void 모두_합쳐_육만_자를_넘는_대화도_줄여_달라고_알려_준다() {
        // given
        String message = "{\"role\":\"user\",\"content\":\"" + "a".repeat(7600) + "\"}";
        String messages = String.join(",", Collections.nCopies(8, message));

        // when
        HttpResponse<String> response = post(PATH, "{\"messages\":[" + messages + "]}");

        // then
        assertThat(response.statusCode()).isEqualTo(413);
        assertBody(response, TOO_LONG);
    }

    @Test
    void JSON이_아니면_받지_않는다() {
        // given / when
        HttpResponse<String> response = postAs(PATH, TALK, "text/plain");

        // then
        assertThat(response.statusCode()).isEqualTo(415);
        assertBody(response, """
                {"error":"JSON 형식의 메시지를 보내 주세요.","crisis":false,"suggest":false}""");
    }

    @Test
    void 로그인하지_않으면_답하지_않는다() {
        // given / when
        HttpResponse<String> response = postWithoutLogin(PATH, TALK);

        // then
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(AI.received()).isEmpty();
    }

    @Test
    void 개인정보_이용에_동의하지_않으면_답하지_않는다() {
        // given
        withdrawConsent();

        // when
        HttpResponse<String> response = post(PATH, TALK);

        // then
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(JSON_MAPPER.readTree(response.body()).path("code").asString()).isEqualTo("consent_required");
        assertThat(AI.received()).isEmpty();
    }

    @Test
    void 일분에_스무_번을_넘으면_잠시_쉬라고_알려_준다() {
        // given
        for (int i = 0; i < 20; i++) {
            post(PATH, "{}");
        }

        // when
        HttpResponse<String> response = post(PATH, TALK);

        // then
        assertThat(response.statusCode()).isEqualTo(429);
        assertThat(response.headers().firstValue("Retry-After")).isPresent();
        assertThat(AI.received()).isEmpty();
    }

    private static String talk(String content) {
        return "{\"messages\":[{\"role\":\"user\",\"content\":\"" + content + "\"}]}";
    }

    private String talkWithHistory() {
        return """
                {"messages":[{"role":"user","content":"오늘 산책하고 왔어"}],
                 "history":{"batchId":"%s","userMessageId":"%s","assistantMessageId":"%s","userAt":%d,"assistantAt":%d}}"""
                .formatted(UUID.randomUUID(), userMessageId, assistantMessageId, USER_AT, APP_ASSISTANT_AT);
    }

    private static String weatherFound() {
        return FakeAiReplies.searched("오늘은 맑아.",
                List.of(FakeAiReplies.citation("날씨", "https://weather.example.com/seoul")));
    }

    private static JsonNode lastRequestToAi() {
        return JSON_MAPPER.readTree(AI.received().getLast().getBody());
    }

    private static List<String> contentsOf(JsonNode requestToAi) {
        return requestToAi.path("input").findValuesAsString("content");
    }

    private static String replyOf(HttpResponse<String> response) {
        return JSON_MAPPER.readTree(response.body()).path("reply").asString();
    }

    private static long assistantAtOf(HttpResponse<String> response) {
        return JSON_MAPPER.readTree(response.body()).path("assistantAt").asLong();
    }

    private static int countMessages(UUID owner) {
        return ADMIN.sql("select count(*) from public.conversation_messages where user_id = :u")
                .param("u", owner).query(Integer.class).single();
    }
}
