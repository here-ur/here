package ur.here.voice.controller.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;
import ur.here.voice.domain.dto.CallStatusResult;

/**
 * GET /api/live/status 응답. 시각은 초 단위 숫자(소수점 아래는 마이크로초).
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public final class CallStatusResponse {

    private static final int MICROS_SCALE = 6;

    private final boolean started;
    private final boolean closed;
    private final BigDecimal deadlineAt;
    private final BigDecimal serverNow;

    public static CallStatusResponse from(CallStatusResult callStatus) {
        BigDecimal deadlineAt = null;
        if (callStatus.getDeadlineAt() != null) {
            deadlineAt = epochSeconds(callStatus.getDeadlineAt());
        }
        BigDecimal serverNow = epochSeconds(callStatus.getCheckedAt());
        return new CallStatusResponse(callStatus.isStarted(), callStatus.isClosed(), deadlineAt, serverNow);
    }

    private static BigDecimal epochSeconds(Instant instant) {
        long wholeSecondMicros = TimeUnit.SECONDS.toMicros(instant.getEpochSecond());
        long restMicros = TimeUnit.NANOSECONDS.toMicros(instant.getNano());
        return BigDecimal.valueOf(wholeSecondMicros + restMicros, MICROS_SCALE);
    }
}
