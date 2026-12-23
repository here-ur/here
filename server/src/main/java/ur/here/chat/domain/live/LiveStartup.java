package ur.here.chat.domain.live;

import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.chat.domain.ChatMessage;
import ur.here.chat.domain.context.ConversationContext;

/**
 * 통화를 시작할 때 음성 모델에 미리 알려 줄 자료. 대화 내용이 들어 있어 toString을 두지 않는다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class LiveStartup {

    private final ConversationContext context;
    /** 통화 전에 나눈 대화, 말한 순서대로 */
    private final List<ChatMessage> recentMessages;

    public static LiveStartup of(ConversationContext context, List<ChatMessage> recentMessages) {
        List<ChatMessage> messages = List.copyOf(recentMessages);
        return new LiveStartup(context, messages);
    }

    /** 기억 기능이 꺼져 있을 때 */
    public static LiveStartup empty() {
        return new LiveStartup(ConversationContext.empty(), List.of());
    }
}
