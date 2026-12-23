package ur.here.memory.domain.dto;

import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 사용자가 방금 했지만 아직 저장되지 않은 말. content는 원문이라 로그에 찍히지 않게 toString을 만들지 않는다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class PendingTurnRequest {

    private final UUID id;
    private final String content;
    /** 앱에서 말한 시각 */
    private final Instant spokenAt;

    public static PendingTurnRequest of(UUID id, String content, Instant spokenAt) {
        return new PendingTurnRequest(id, content, spokenAt);
    }
}
