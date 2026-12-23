package ur.here.common.ai;

import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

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
    /** 회원이 화면에서 기다리는 요청인지 */
    private final boolean memberWaiting;

    /** 백그라운드 요약·분석: 요약 모델로 보내고, 잠깐의 실패는 다시 보낸다 */
    public static StructuredRequest of(String name, String instructions, String input, Map<String, Object> schema,
            ReasoningEffort effort, int maxOutputTokens) {
        return new StructuredRequest(name, instructions, input, Map.copyOf(schema), effort, maxOutputTokens, false);
    }

    /** 회원이 기다리는 요청: 채팅 모델로 한 번만 보낸다 */
    public static StructuredRequest forWaitingMember(String name, String instructions, String input, Map<String, Object> schema,
            ReasoningEffort effort, int maxOutputTokens) {
        return new StructuredRequest(name, instructions, input, Map.copyOf(schema), effort, maxOutputTokens, true);
    }
}
