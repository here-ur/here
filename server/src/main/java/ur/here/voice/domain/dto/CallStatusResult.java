package ur.here.voice.domain.dto;

import java.time.Instant;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;

/**
 * 앱이 통화 화면에 쓰는 통화 상태. 마감까지 남은 시간은 서버 시각(checkedAt)과 비교해 계산한다.
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class CallStatusResult {

    private final boolean started;
    private final boolean closed;
    /** 아직 시작 전이면 없을 수 있다 */
    private final Instant deadlineAt;
    private final Instant checkedAt;

    public static CallStatusResult of(boolean started, boolean closed, Instant deadlineAt, Instant checkedAt) {
        return new CallStatusResult(started, closed, deadlineAt, checkedAt);
    }
}
