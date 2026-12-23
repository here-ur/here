package ur.here.report.domain.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.report.domain.ActivityDay;
import ur.here.report.domain.DayStats;

/**
 * 앱이 기기에 모아 둔 활동 기록. 미래 날짜는 거절하고, 보관 기간(1년)이 지난 날은 뺀다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ActivityRequest {

    public static final int MAX_DAYS = 366;
    public static final int MAX_CHOICES = 2_000;
    public static final int MAX_PRACTICES = 9_000;

    private final List<DayStats> days;
    private final List<ChoiceRequest> choices;
    private final List<PracticeRequest> practices;

    public static ActivityRequest of(List<DayStats> days, List<ChoiceRequest> choices,
            List<PracticeRequest> practices, Instant now) {
        List<DayStats> keptDays = days.stream()
                .filter(dayStats -> isKept(dayStats.getDate(), now))
                .toList();
        List<ChoiceRequest> keptChoices = choices.stream()
                .filter(choice -> choice.isSetting() || isKept(choice.getDay(), now))
                .toList();
        List<PracticeRequest> keptPractices = practices.stream()
                .filter(practice -> isKept(practice.getDay(), now))
                .toList();
        return new ActivityRequest(keptDays, keptChoices, keptPractices);
    }

    private static boolean isKept(LocalDate day, Instant now) {
        if (day.isAfter(ActivityDay.today(now))) {
            throw new BusinessException(ErrorCode.INVALID_ACTIVITY);
        }
        return !day.isBefore(ActivityDay.expiredBefore(now));
    }
}
