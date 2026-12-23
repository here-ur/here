package ur.here.report.domain.dto;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.report.domain.enums.ChoiceKind;

/**
 * 앱이 저장해 달라고 보낸 활동 선택 하나.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ChoiceRequest {

    /** 날짜와 상관없는 설정(표정 고르기 허락)을 저장하는 날짜 */
    private static final LocalDate SETTING_DAY = LocalDate.EPOCH;
    /** 기기 시계가 조금 빠른 것은 봐준다 */
    private static final Duration CLOCK_SKEW = Duration.ofMinutes(5);

    private final ChoiceKind kind;
    private final LocalDate day;
    /** 고른 값(JSON) */
    private final String value;
    /** 고른 시각(ms). 여러 기기에서 고르면 늦은 쪽이 남는다 */
    private final long changedAt;

    /** 글자로 고른 값. text가 없으면(null) 비운 것이다 */
    public static ChoiceRequest ofText(ChoiceKind kind, LocalDate day, String text, long changedAt, Instant now) {
        boolean allowed = text == null ? kind.isEmptyAllowed() : kind.getAllowedTexts().contains(text);
        requireAllowed(allowed && isPastTime(changedAt, now));
        LocalDate savedDay = kind == ChoiceKind.SKY ? SETTING_DAY : day;
        String value = text == null ? "null" : "\"" + text + "\"";
        return new ChoiceRequest(kind, savedDay, value, changedAt);
    }

    /** 시각(ms)으로 남기는 값. TRIED에만 있다 */
    public static ChoiceRequest ofTime(ChoiceKind kind, LocalDate day, long time, long changedAt, Instant now) {
        requireAllowed(kind == ChoiceKind.TRIED && isPastTime(time, now) && isPastTime(changedAt, now));
        return new ChoiceRequest(kind, day, Long.toString(time), changedAt);
    }

    private static boolean isPastTime(long time, Instant now) {
        Instant latestAllowed = now.plus(CLOCK_SKEW);
        return time >= 0 && time <= latestAllowed.toEpochMilli();
    }

    private static void requireAllowed(boolean allowed) {
        if (!allowed) {
            throw new BusinessException(ErrorCode.INVALID_ACTIVITY);
        }
    }

    /** 날짜 없이 한 줄만 두는 설정인지(보관 기간으로 거르지 않는다) */
    public boolean isSetting() {
        return kind == ChoiceKind.SKY;
    }
}
