package ur.here.chat.domain.context;

import java.util.List;
import java.util.OptionalLong;
import lombok.Builder;
import lombok.Getter;
import ur.here.chat.domain.ChatMessage;
import ur.here.chat.domain.ConversationMode;

/**
 * 지시문을 만들 때 필요한 이번 대화의 상태. 대화 내용이 있어 toString을 만들지 않는다.
 */
@Getter
@Builder
public final class PromptOptions {

    private final ConversationMode mode;
    /** 이번 화면의 대화. 마지막이 회원의 말이면 그 말에 답한다 */
    @Builder.Default
    private final List<ChatMessage> recentMessages = List.of();
    /** 이번 화면 이전의 대화 */
    @Builder.Default
    private final List<ChatMessage> previousMessages = List.of();
    /** 통화를 시작할 때 넘기는 앞선 대화 */
    @Builder.Default
    private final List<ChatMessage> liveHistory = List.of();
    @Builder.Default
    private final OptionalLong minutesSincePrevious = OptionalLong.empty();

    /** 방금 회원이 한 말. 마지막이 회원의 말이 아니면 빈 글자 */
    public String findLatestUserText() {
        if (recentMessages.isEmpty() || !recentMessages.getLast().isUser()) {
            return "";
        }
        return recentMessages.getLast().getContent();
    }
}
