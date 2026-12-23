package ur.here.memory.domain.dto;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.domain.ConversationMessage;
import ur.here.memory.domain.enums.MessageRole;

/**
 * 앱이 저장해 달라고 보낸 말 한 줄. content는 원문이라 로그에 찍히지 않게 toString을 만들지 않는다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class MessageRequest {

    private static final int MAX_CONTENT_LENGTH = 8_000;
    /** 기기 시계가 조금 빠른 것은 봐준다 */
    private static final Duration CLOCK_SKEW = Duration.ofMinutes(5);

    private final UUID id;
    private final MessageRole role;
    private final String content;
    /** 앱에서 말한 시각 */
    private final Instant spokenAt;

    /** 빈 말, 너무 긴 말, 보관 기간(30일)이 지났거나 미래인 말은 거절한다 */
    public static MessageRequest of(UUID id, MessageRole role, String content, Instant spokenAt, Instant now) {
        boolean contentAllowed = !content.isBlank() && content.length() <= MAX_CONTENT_LENGTH;
        Instant keptAfter = ConversationMessage.keptAfter(now);
        Instant latestAllowed = now.plus(CLOCK_SKEW);
        boolean timeAllowed = spokenAt.isAfter(keptAfter) && !spokenAt.isAfter(latestAllowed);
        if (!contentAllowed || !timeAllowed) {
            throw new BusinessException(ErrorCode.INVALID_CONVERSATION_BATCH);
        }
        return new MessageRequest(id, role, content, spokenAt);
    }
}
