package ur.here.memory.controller.request;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.request.RequestBodyRule;
import ur.here.memory.domain.dto.ConversationBatchRequest;
import ur.here.memory.domain.dto.MessageRequest;
import ur.here.memory.domain.enums.MessageRole;

/** 대화 묶음 저장 요청. 말 12개를 담을 수 있는 크기까지 받는다 */
@Getter
@NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
@RequestBodyRule(maxBytes = 100_000, invalid = ErrorCode.INVALID_CONVERSATION_BATCH)
public class ConversationSaveRequest {

    private UUID id;
    private List<Message> messages;

    /** 개수·길이·시각 규칙은 ConversationBatchRequest와 MessageRequest가 확인한다 */
    public ConversationBatchRequest toBatchRequest(Instant now) {
        if (id == null || messages == null) {
            throw invalid();
        }
        List<MessageRequest> messageRequests = new ArrayList<>();
        for (Message message : messages) {
            if (message == null) {
                throw invalid();
            }
            MessageRequest messageRequest = message.toMessageRequest(now);
            messageRequests.add(messageRequest);
        }
        return ConversationBatchRequest.of(id, messageRequests);
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.INVALID_CONVERSATION_BATCH);
    }

    @Getter
    @NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
    static class Message {

        private UUID id;
        private String role;
        private String content;
        /** 앱에서 말한 시각(ms) */
        private Double at;

        private MessageRequest toMessageRequest(Instant now) {
            if (id == null || content == null || at == null) {
                throw invalid();
            }
            MessageRole messageRole = MessageRole.find(role).orElseThrow(ConversationSaveRequest::invalid);
            Instant spokenAt = Instant.ofEpochMilli(at.longValue());
            return MessageRequest.of(id, messageRole, content, spokenAt, now);
        }
    }
}
