package ur.here.common.ai;

import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.Getter;
import tools.jackson.databind.node.ArrayNode;

/**
 * 대화에 이어질 답을 받는 요청. 대화 내용이 있어 toString을 만들지 않는다.
 */
@Getter
@Builder
public final class AiReplyRequest {

    private final String instructions;
    /** 대화와, 도구를 쓴 뒤라면 그 결과까지 */
    private final ArrayNode input;
    /** AI가 쓸 수 있는 도구 설명 */
    @Builder.Default
    private final List<Map<String, Object>> tools = List.of();
    /** 이번 답에서 도구를 써도 되는지. 도구 결과를 받은 뒤에는 글로만 답하게 막는다 */
    private final boolean toolAllowed;
    private final ReasoningEffort effort;
}
