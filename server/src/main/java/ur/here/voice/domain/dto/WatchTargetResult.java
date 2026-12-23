package ur.here.voice.domain.dto;

import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;

/**
 * 감시자가 선점한 통화 정보(선점한 순간의 값).
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class WatchTargetResult {

    private final UUID watchId;
    private final UUID callId;
    private final String providerSessionId;
    private final boolean awaitingStart;
    private final Instant deadlineAt;
    private final boolean closeDue;

    /** 선점한 순간의 통화 정보 */
    public static WatchTargetResult of(UUID watchId, UUID callId, String providerSessionId, boolean awaitingStart,
            Instant deadlineAt, boolean closeDue) {
        return new WatchTargetResult(watchId, callId, providerSessionId, awaitingStart, deadlineAt, closeDue);
    }
}
