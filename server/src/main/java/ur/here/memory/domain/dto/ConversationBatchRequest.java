package ur.here.memory.domain.dto;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

/**
 * 앱이 한 번에 저장해 달라고 보낸 대화 묶음.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ConversationBatchRequest {

    public static final int MAX_MESSAGES = 12;
    private static final int MAX_TOTAL_LENGTH = 24_000;

    private final UUID id;
    private final List<MessageRequest> messages;

    /** 1~12개, 원문 ID가 겹치지 않고 모두 합쳐 24,000자까지 */
    public static ConversationBatchRequest of(UUID id, List<MessageRequest> messages) {
        Set<UUID> messageIds = new HashSet<>();
        int totalLength = 0;
        for (MessageRequest message : messages) {
            messageIds.add(message.getId());
            totalLength += message.getContent().length();
        }
        boolean countAllowed = !messages.isEmpty() && messages.size() <= MAX_MESSAGES;
        boolean hasDuplicateId = messageIds.size() != messages.size();
        if (!countAllowed || hasDuplicateId || totalLength > MAX_TOTAL_LENGTH) {
            throw new BusinessException(ErrorCode.INVALID_CONVERSATION_BATCH);
        }
        return new ConversationBatchRequest(id, List.copyOf(messages));
    }
}
