package ur.here.voice.domain.dto;

import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;

/**
 * 하루 또는 한 달의 음성 사용량: 한도, 쓴 초, 0으로 돌아가는 시각.
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class UsagePeriodResult {

    private final Duration limit;
    private final double usedSeconds;
    private final Instant resetAt;

    public static UsagePeriodResult of(Duration limit, double usedSeconds, Instant resetAt) {
        return new UsagePeriodResult(limit, usedSeconds, resetAt);
    }
}
