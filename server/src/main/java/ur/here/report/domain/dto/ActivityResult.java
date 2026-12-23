package ur.here.report.domain.dto;

import java.util.List;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.report.domain.ActivityChoice;
import ur.here.report.domain.DayStats;
import ur.here.report.domain.PracticeEvent;

/**
 * 계정에 저장된 활동 기록 전부(보관 기간 안).
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ActivityResult {

    private final List<DayStats> days;
    private final List<ActivityChoice> choices;
    private final List<PracticeEvent> practices;

    public static ActivityResult of(List<DayStats> days, List<ActivityChoice> choices, List<PracticeEvent> practices) {
        return new ActivityResult(days, choices, practices);
    }
}
