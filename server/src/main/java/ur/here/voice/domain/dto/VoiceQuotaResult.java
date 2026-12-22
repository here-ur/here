package ur.here.voice.domain.dto;

import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;

/**
 * 메뉴에 보이는 남은 음성 시간의 재료: 통화 한 번 한도, 오늘·이번 달 사용량, 지금 통화 중인지.
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class VoiceQuotaResult {

    private final Duration perCallLimit;
    private final boolean activeCall;
    private final UsagePeriodResult day;
    private final UsagePeriodResult month;
    private final Instant checkedAt;

    public static VoiceQuotaResult of(Duration perCallLimit, boolean activeCall, UsagePeriodResult day,
            UsagePeriodResult month, Instant checkedAt) {
        return new VoiceQuotaResult(perCallLimit, activeCall, day, month, checkedAt);
    }
}
