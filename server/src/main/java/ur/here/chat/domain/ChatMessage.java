package ur.here.chat.domain;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.memory.domain.enums.MessageRole;

/**
 * 답변을 만들 때 참고하는 대화 한 마디. content는 원문이라 로그에 찍히지 않게 toString을 만들지 않는다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ChatMessage {

    private final MessageRole role;
    private final String content;

    public static ChatMessage of(MessageRole role, String content) {
        return new ChatMessage(role, content);
    }

    public boolean isUser() {
        return role == MessageRole.USER;
    }

    /** 뒤에서부터 maxChars글자만 남긴다 */
    public ChatMessage keepLast(int maxChars) {
        if (content.length() <= maxChars) {
            return this;
        }
        String lastChars = content.substring(content.length() - maxChars);
        return new ChatMessage(role, lastChars);
    }
}
