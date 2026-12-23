package ur.here.common.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

class RunyourAiClientTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final Map<String, Object> SUMMARY_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of("summary", Map.of("type", "string")),
            "required", List.of("summary"),
            "additionalProperties", false);

    private final FakeAiServer server = FakeAiServer.start();
    private final AiClient client = TestAiClients.against(server);
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @AfterEach
    void stop() {
        server.close();
    }

    private static StructuredRequest summaryRequest() {
        return StructuredRequest.of("conversation_summary", "요약해", "{\"messages\":[]}", SUMMARY_SCHEMA, ReasoningEffort.LOW, 2048);
    }

    /** 생각 과정 항목과 답 항목이 함께 오는 정상 응답 */
    private static String completed(String answerJson) {
        String escaped = answerJson.replace("\"", "\\\"");
        return """
                {"status":"completed","output":[
                  {"type":"reasoning","summary":[]},
                  {"type":"message","role":"assistant","content":[{"type":"output_text","text":"%s"}]}
                ]}""".formatted(escaped);
    }

    private static String embeddingOf(String values) {
        return "{\"model\":\"openai/text-embedding-3-large\",\"data\":[{\"embedding\":[" + values + "]}]}";
    }

    private static String vector(double value) {
        return IntStream.range(0, AiClient.EMBEDDING_DIMENSIONS)
                .mapToObj(i -> Double.toString(value))
                .collect(Collectors.joining(","));
    }

    @Test
    void 답_항목의_글자만_모아_JSON으로_돌려준다() {
        // given
        server.reply(200, completed("{\"summary\":\"사용자는 산책을 좋아한다고 말했다\"}"));

        // when
        JsonNode result = client.structuredResponse(summaryRequest(), TIMEOUT);

        // then
        assertThat(result.path("summary").asString()).isEqualTo("사용자는 산책을 좋아한다고 말했다");
    }

    @Test
    void Next와_같은_형식으로_요청한다() {
        // given
        server.reply(200, completed("{\"summary\":\"요약\"}"));

        // when
        client.structuredResponse(summaryRequest(), TIMEOUT);

        // then: 저장하지 않음, 생각 정도, JSON 스키마 강제, 키는 헤더로
        FakeAiServer.Received request = server.received().getFirst();
        JsonNode body = jsonMapper.readTree(request.getBody());
        assertThat(request.getPath()).isEqualTo("/v1/responses");
        assertThat(request.getAuthorization()).isEqualTo("Bearer test-key");
        assertThat(body.path("model").asString()).isEqualTo("openai/gpt-6-luna");
        assertThat(body.path("store").asBoolean()).isFalse();
        assertThat(body.path("reasoning").path("effort").asString()).isEqualTo("low");
        assertThat(body.path("text").path("format").path("type").asString()).isEqualTo("json_schema");
        assertThat(body.path("text").path("format").path("strict").asBoolean()).isTrue();
        assertThat(body.path("input").get(0).path("content").asString()).isEqualTo("{\"messages\":[]}");
    }

    @Test
    void 잠깐_막히면_다시_보내서_성공한다() {
        // given: 429 → 503 → 성공
        server.reply(429, "{}");
        server.reply(503, "{}");
        server.reply(200, completed("{\"summary\":\"요약\"}"));

        // when
        JsonNode result = client.structuredResponse(summaryRequest(), TIMEOUT);

        // then
        assertThat(result.path("summary").asString()).isEqualTo("요약");
        assertThat(server.received()).hasSize(3);
    }

    @Test
    void 세_번_모두_막히면_실패한다() {
        // given
        server.reply(503, "{}");
        server.reply(503, "{}");
        server.reply(503, "{}");
        server.reply(200, completed("{\"summary\":\"요약\"}"));

        // when / then: 네 번째는 보내지 않음
        assertThatThrownBy(() -> client.structuredResponse(summaryRequest(), TIMEOUT))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AI_UNAVAILABLE);
        assertThat(server.received()).hasSize(3);
    }

    @Test
    void 오래_기다리라고_하면_다시_보내지_않는다() {
        // given: 크레딧 소진 등으로 60초 뒤에 오라고 함
        server.reply(429, Map.of("Retry-After", "60"), "{}");

        // when / then
        assertThatThrownBy(() -> client.structuredResponse(summaryRequest(), TIMEOUT))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AI_BUSY);
        assertThat(server.received()).hasSize(1);
    }

    @Test
    void 요청이_잘못되면_다시_보내지_않는다() {
        // given
        server.reply(400, "{}");

        // when / then
        assertThatThrownBy(() -> client.structuredResponse(summaryRequest(), TIMEOUT))
                .isInstanceOf(BusinessException.class);
        assertThat(server.received()).hasSize(1);
    }

    @Test
    void 완료되지_않은_답은_실패로_본다() {
        // given: 출력 한도에 걸려 끊긴 답
        server.reply(200, "{\"status\":\"incomplete\",\"output\":[]}");

        // when / then
        assertThatThrownBy(() -> client.structuredResponse(summaryRequest(), TIMEOUT))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AI_INVALID_RESPONSE);
    }

    @Test
    void 너무_큰_응답은_읽지_않는다() {
        // given: 128KB 초과
        String huge = "{\"status\":\"completed\",\"output\":[],\"padding\":\"" + "가".repeat(50_000) + "\"}";
        server.reply(200, huge);

        // when / then
        assertThatThrownBy(() -> client.structuredResponse(summaryRequest(), TIMEOUT))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AI_INVALID_RESPONSE);
    }

    @Test
    void 임베딩은_1536개_숫자로_받는다() {
        // given
        server.reply(200, embeddingOf(vector(0.01)));

        // when
        float[] embedding = client.embedding("사용자는 산책을 좋아한다", TIMEOUT);

        // then
        assertThat(embedding).hasSize(1536);
        JsonNode body = jsonMapper.readTree(server.received().getFirst().getBody());
        assertThat(body.path("model").asString()).isEqualTo("openai/text-embedding-3-large");
        assertThat(body.path("dimensions").asInt()).isEqualTo(1536);
    }

    @Test
    void 차원이_다른_임베딩은_실패로_본다() {
        // given
        server.reply(200, embeddingOf("0.1,0.2,0.3"));

        // when / then
        assertThatThrownBy(() -> client.embedding("산책", TIMEOUT))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AI_INVALID_RESPONSE);
    }

    @Test
    void 모두_0인_임베딩은_실패로_본다() {
        // given
        server.reply(200, embeddingOf(vector(0)));

        // when / then
        assertThatThrownBy(() -> client.embedding("산책", TIMEOUT))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AI_INVALID_RESPONSE);
    }

    @Test
    void 너무_긴_글은_임베딩하지_않는다() {
        // given / when / then: 1600자 초과는 보내지도 않음
        assertThatThrownBy(() -> client.embedding("가".repeat(1601), TIMEOUT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(server.received()).isEmpty();
    }

    @Test
    void 회원이_기다리는_요청은_대화_모델로_한_번만_보낸다() {
        // given
        server.reply(503, "{}");
        StructuredRequest request = StructuredRequest.forWaitingMember("report_sky", "골라", "[]", SUMMARY_SCHEMA, ReasoningEffort.LOW, 2048);

        // when / then
        assertThatThrownBy(() -> client.structuredResponse(request, TIMEOUT))
                .extracting("errorCode").isEqualTo(ErrorCode.AI_UNAVAILABLE);
        assertThat(server.received()).hasSize(1);
        JsonNode body = jsonMapper.readTree(server.received().getFirst().getBody());
        assertThat(body.path("model").asString()).isEqualTo("chat-model");
    }

    @Test
    @Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void 답이_도중에_멈추면_정해진_시간까지만_기다린다() {
        // given
        server.reply(200, completed("{\"summary\":\"요약\"}"));
        server.stallBody();
        Duration shortTimeout = Duration.ofMillis(500);

        // when / then
        try {
            assertThatThrownBy(() -> client.structuredResponse(summaryRequest(), shortTimeout))
                    .extracting("errorCode").isEqualTo(ErrorCode.AI_TIMEOUT);
        } finally {
            server.releaseBody();
        }
    }

    @Test
    void 시간이_빠듯한_요약_모델_요청은_한_번만_보낸다() {
        // given
        server.reply(503, "{}");
        StructuredRequest request = StructuredRequest.withoutRetry("backend_context", "분석해", "[]", SUMMARY_SCHEMA, ReasoningEffort.NONE, 4096);

        // when / then
        assertThatThrownBy(() -> client.structuredResponse(request, TIMEOUT))
                .extracting("errorCode").isEqualTo(ErrorCode.AI_UNAVAILABLE);
        assertThat(server.received()).hasSize(1);
        JsonNode body = jsonMapper.readTree(server.received().getFirst().getBody());
        assertThat(body.path("model").asString()).isEqualTo("openai/gpt-6-luna");
    }

    @ParameterizedTest
    @CsvSource({"401, AI_KEY_REJECTED", "403, AI_KEY_REJECTED", "504, AI_TIMEOUT", "500, AI_UNAVAILABLE", "400, AI_REQUEST_REJECTED"})
    void AI_서버의_오류를_앱이_아는_오류로_바꾼다(int status, ErrorCode expected) {
        // given
        server.reply(status, "{}");
        StructuredRequest request = StructuredRequest.forWaitingMember("report_sky", "골라", "[]", SUMMARY_SCHEMA, ReasoningEffort.LOW, 2048);

        // when / then
        assertThatThrownBy(() -> client.structuredResponse(request, TIMEOUT))
                .extracting("errorCode").isEqualTo(expected);
    }

    @Test
    void 웹_검색은_검색을_꼭_한_번_하게_요청한다() {
        // given
        server.reply(200, completed("{}"));

        // when
        client.webSearch("찾아", "오늘 날씨", TIMEOUT);

        // then
        JsonNode body = jsonMapper.readTree(server.received().getFirst().getBody());
        assertThat(body.path("tools").get(0).path("type").asString()).isEqualTo("web_search");
        assertThat(body.path("tool_choice").asString()).isEqualTo("required");
        assertThat(body.path("max_tool_calls").asInt()).isEqualTo(1);
        assertThat(body.path("store").asBoolean()).isFalse();
    }

    @Test
    void 대화의_답은_제공사에_저장하지_않게_요청한다() {
        // given
        server.reply(200, completed("그랬구나"));
        AiReplyRequest request = AiReplyRequest.builder()
                .instructions("답해")
                .input(jsonMapper.createArrayNode())
                .toolAllowed(false)
                .effort(ReasoningEffort.MEDIUM)
                .build();

        // when
        client.reply(request, TIMEOUT);

        // then
        JsonNode body = jsonMapper.readTree(server.received().getFirst().getBody());
        assertThat(body.path("store").asBoolean(true)).isFalse();
        assertThat(body.path("reasoning").path("effort").asString()).isEqualTo("medium");
        assertThat(body.path("tool_choice").asString()).isEqualTo("none");
    }
}
