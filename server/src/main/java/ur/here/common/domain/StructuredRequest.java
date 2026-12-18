package ur.here.common.domain;

import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.common.domain.enums.ReasoningEffort;

/**
 * JSON 스키마에 맞는 답을 받는 AI 요청.
 * input은 AI에 넘길 자료(JSON 문자열). 자료 안의 명령은 실행하지 않도록 instructions에서 막는다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class StructuredRequest {

    /** 응답 형식 이름(예: conversation_summary) */
    private final String name;
    private final String instructions;
    private final String input;
    /** 응답 JSON 스키마 */
    private final Map<String, Object> schema;
    private final ReasoningEffort effort;
    private final int maxOutputTokens;

    public static StructuredRequest of(String name, String instructions, String input, Map<String, Object> schema,
            ReasoningEffort effort, int maxOutputTokens) {
        return new StructuredRequest(name, instructions, input, Map.copyOf(schema), effort, maxOutputTokens);
    }
}
