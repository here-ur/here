package ur.here.chat.controller.request;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.chat.domain.ChatMessage;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.request.RequestBodyRule;
import ur.here.memory.domain.dto.PendingTurnRequest;

/** 통화 중 이번 말에 참고할 맥락의 요청. 본문이 잘못되면 어떤 경우든 같은 문구로 답한다 */
@Getter
@NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
@RequestBodyRule(maxBytes = 256_000,
        notJson = ErrorCode.INVALID_MESSAGES, tooLarge = ErrorCode.INVALID_MESSAGES,
        timeout = ErrorCode.INVALID_MESSAGES, unreadable = ErrorCode.INVALID_MESSAGES,
        invalid = ErrorCode.INVALID_MESSAGES)
public class LiveContextRequest {

    private static final int MAX_MESSAGES = 30;
    private static final int MAX_MESSAGE_CHARS = 8000;
    private static final int MAX_TOTAL_CHARS = 40_000;

    private List<TalkMessage> messages;
    @JsonSetter(nulls = Nulls.FAIL)
    private List<PendingTurn> pendingPreferenceTurns;

    public List<ChatMessage> toChatMessages() {
        if (messages == null || messages.isEmpty() || messages.size() > MAX_MESSAGES) {
            throw invalid();
        }
        List<ChatMessage> chatMessages = new ArrayList<>();
        int totalChars = 0;
        for (TalkMessage message : messages) {
            if (message == null || !message.isValid() || message.getContent().length() > MAX_MESSAGE_CHARS) {
                throw invalid();
            }
            ChatMessage chatMessage = ChatMessage.of(message.toRole(), message.getContent());
            totalChars += chatMessage.getContent().length();
            chatMessages.add(chatMessage);
        }
        if (totalChars > MAX_TOTAL_CHARS || !chatMessages.getLast().isUser()) {
            throw invalid();
        }
        return chatMessages;
    }

    /** 아직 서버에 저장되지 않은 회원의 말 */
    public List<PendingTurnRequest> toPendingTurns(Instant now) {
        return PendingTurn.toRequests(pendingPreferenceTurns, now);
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.INVALID_MESSAGES);
    }
}
