package ur.here.chat.service.reply;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;
import ur.here.chat.service.search.ReplySearcher;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

/**
 * AI가 보낸 답을 읽은 것: 글, 또는 검색하겠다는 요청. 약속과 다른 모양이면 AI_INVALID_RESPONSE.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class AiReply {

    static final int MAX_TEXT_CHARS = 8000;
    private static final int MAX_ITEMS = 20;
    private static final Pattern CALL_ID = Pattern.compile("[\\w-]{1,200}");

    private final String text;
    /** 요청 ID별 검색 인자(JSON) */
    private final Map<String, String> searchCalls;
    /** 받은 항목 그대로. 검색 결과를 보낼 때 함께 돌려보낸다 */
    private final JsonNode output;

    static AiReply read(JsonNode response, boolean searchAllowed) {
        JsonNode output = response.path("output");
        if (!output.isArray() || output.size() > MAX_ITEMS) {
            throw invalid();
        }
        List<String> texts = new ArrayList<>();
        Map<String, String> searchCalls = new LinkedHashMap<>();
        for (JsonNode item : output) {
            String type = item.path("type").asString("");
            if ("message".equals(type)) {
                addTexts(texts, item);
            } else if ("function_call".equals(type) && searchAllowed) {
                addSearchCall(searchCalls, item);
            } else if (!"reasoning".equals(type)) {
                throw invalid();
            }
        }
        String text = String.join("\n", texts).strip();
        boolean completed = "completed".equals(response.path("status").asString(""));
        if (!completed || text.length() > MAX_TEXT_CHARS) {
            throw invalid();
        }
        return new AiReply(text, searchCalls, output);
    }

    private static void addTexts(List<String> texts, JsonNode message) {
        boolean fromAssistant = "assistant".equals(message.path("role").asString(""));
        JsonNode content = message.path("content");
        if (!fromAssistant || !content.isArray() || !isCompleted(message)) {
            throw invalid();
        }
        for (JsonNode part : content) {
            String text = textOf(part);
            texts.add(text);
        }
    }

    /** 답하지 않겠다는 말(refusal)도 답으로 보여 준다 */
    private static String textOf(JsonNode part) {
        String type = part.path("type").asString("");
        JsonNode text = part.path("refusal".equals(type) ? "refusal" : "text");
        boolean knownType = "output_text".equals(type) || "refusal".equals(type);
        if (!knownType || !text.isString()) {
            throw invalid();
        }
        return text.asString();
    }

    private static void addSearchCall(Map<String, String> searchCalls, JsonNode call) {
        boolean searchTool = ReplySearcher.TOOL_NAME.equals(call.path("name").asString(""));
        String callId = call.path("call_id").asString("");
        JsonNode arguments = call.path("arguments");
        boolean validId = CALL_ID.matcher(callId).matches() && !searchCalls.containsKey(callId);
        if (!searchTool || !validId || !arguments.isString() || !isCompleted(call)) {
            throw invalid();
        }
        searchCalls.put(callId, arguments.asString());
    }

    /** 상태가 없으면 끝난 항목으로 본다 */
    private static boolean isCompleted(JsonNode item) {
        JsonNode status = item.path("status");
        return status.isMissingNode() || "completed".equals(status.asString(""));
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
    }
}
