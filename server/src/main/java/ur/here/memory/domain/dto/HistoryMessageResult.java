package ur.here.memory.domain.dto;

import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.memory.domain.enums.MessageRole;

/**
 * 이전 대화의 말 한 줄. content는 복호화한 원문이라 로그에 찍히지 않게 toString을 만들지 않는다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class HistoryMessageResult {

    private final UUID id;
    private final MessageRole role;
    private final String content;
    private final Instant createdAt;

    public static HistoryMessageResult of(UUID id, MessageRole role, String content, Instant createdAt) {
        return new HistoryMessageResult(id, role, content, createdAt);
    }
}
