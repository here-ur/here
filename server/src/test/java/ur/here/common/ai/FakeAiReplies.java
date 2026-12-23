package ur.here.common.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/**
 * 가짜 AI 서버가 돌려줄 정상 응답 모양.
 */
public final class FakeAiReplies {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private FakeAiReplies() {
    }

    /** 답이 answerJson인 응답 */
    public static String completed(String answerJson) {
        Map<String, Object> text = Map.of("type", "output_text", "text", answerJson);
        Map<String, Object> message = Map.of("type", "message", "role", "assistant", "content", List.of(text));
        return JSON_MAPPER.writeValueAsString(Map.of("status", "completed", "output", List.of(message)));
    }

    /** 검색을 마치고 글과 출처를 답한 응답 */
    public static String searched(String answerText, List<Map<String, String>> citations) {
        List<Map<String, String>> annotations = new ArrayList<>(citations);
        Map<String, Object> search = Map.of("type", "web_search_call", "status", "completed");
        Map<String, Object> text = Map.of("type", "output_text", "text", answerText, "annotations", annotations);
        Map<String, Object> message = Map.of("type", "message", "role", "assistant", "content", List.of(text));
        return JSON_MAPPER.writeValueAsString(Map.of("status", "completed", "output", List.of(search, message)));
    }

    /** 답하기 전에 웹 검색을 요청한 응답 */
    public static String searchRequested(String query) {
        String arguments = JSON_MAPPER.writeValueAsString(Map.of("query", query));
        Map<String, Object> call = Map.of(
                "type", "function_call", "name", "search_web", "call_id", "call_1", "arguments", arguments);
        return JSON_MAPPER.writeValueAsString(Map.of("status", "completed", "output", List.of(call)));
    }

    public static Map<String, String> citation(String title, String url) {
        return Map.of("type", "url_citation", "title", title, "url", url);
    }

    public static String embedding(float[] values) {
        return "{\"model\":\"openai/text-embedding-3-large\",\"data\":[{\"embedding\":" + JSON_MAPPER.writeValueAsString(values) + "}]}";
    }

    /** 앞 두 차원만 채운 임베딩 벡터. (1, 0)과 (0, 1)은 뜻이 전혀 다르다 */
    public static float[] vector(float first, float second) {
        float[] values = new float[AiClient.EMBEDDING_DIMENSIONS];
        values[0] = first;
        values[1] = second;
        return values;
    }
}
