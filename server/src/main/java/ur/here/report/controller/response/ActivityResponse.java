package ur.here.report.controller.response;

import com.fasterxml.jackson.annotation.JsonRawValue;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.report.domain.ActivityChoice;
import ur.here.report.domain.DayStats;
import ur.here.report.domain.PracticeEvent;
import ur.here.report.domain.dto.ActivityResult;

/**
 * /api/activity 응답. 앱은 이 기록으로 기기에 있는 기록을 바꾼다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ActivityResponse {

    private final List<Day> days;
    private final List<Choice> choices;
    private final List<Practice> practices;

    public static ActivityResponse from(ActivityResult activityResult) {
        List<Day> days = activityResult.getDays().stream().map(Day::from).toList();
        List<Choice> choices = activityResult.getChoices().stream().map(Choice::from).toList();
        List<Practice> practices = activityResult.getPractices().stream().map(Practice::from).toList();
        return new ActivityResponse(days, choices, practices);
    }

    @Getter
    @EqualsAndHashCode
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Day {

        private final LocalDate date;
        private final int said;
        private final int replies;
        private final List<Integer> hours;
        private final Map<String, Integer> words;
        private final boolean crisis;

        private static Day from(DayStats dayStats) {
            return new Day(dayStats.getDate(), dayStats.getSaid(), dayStats.getReplies(), dayStats.getHours(),
                    dayStats.getWords(), dayStats.isCrisis());
        }
    }

    @Getter
    @EqualsAndHashCode
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Choice {

        private final String kind;
        private final LocalDate day;
        /** 저장된 JSON 그대로(글자, 숫자 또는 null) */
        @JsonRawValue
        private final String value;
        private final long at;

        private static Choice from(ActivityChoice activityChoice) {
            return new Choice(activityChoice.getKind(), activityChoice.getDay(), activityChoice.getValue(),
                    activityChoice.getChangedAt());
        }
    }

    @Getter
    @EqualsAndHashCode
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Practice {

        private final LocalDate day;
        private final String id;
        private final String action;

        private static Practice from(PracticeEvent practiceEvent) {
            return new Practice(practiceEvent.getDay(), practiceEvent.getPracticeId(), practiceEvent.getAction());
        }
    }
}
