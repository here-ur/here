package ur.here.chat.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 글 대화인지 음성 대화인지.
 */
@Getter
@RequiredArgsConstructor
public enum ConversationMode {
    CHAT("chat"), VOICE("voice");

    private final String code;
}
