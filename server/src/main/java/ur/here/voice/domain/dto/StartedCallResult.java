package ur.here.voice.domain.dto;

import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 연결된 통화. deadlineAt은 시작이 확인될 때까지 기다리는 시각이고, 확인되면 남은 한도로 다시 정해진다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class StartedCallResult {

    private final LiveSessionResult session;
    private final Instant deadlineAt;

    public static StartedCallResult of(LiveSessionResult session, Instant deadlineAt) {
        return new StartedCallResult(session, deadlineAt);
    }
}
