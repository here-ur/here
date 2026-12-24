package ur.here.report.controller.request;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import tools.jackson.databind.JsonNode;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.request.RequestBodyRule;
import ur.here.report.domain.DayStats;
import ur.here.report.domain.dto.ActivityRequest;
import ur.here.report.domain.dto.ChoiceRequest;
import ur.here.report.domain.dto.PracticeRequest;
import ur.here.report.domain.enums.ChoiceKind;

/**
 * 기기에 모아 둔 활동 기록. 1년치를 한 번에 보낼 수 있는 크기까지 받는다.
 * 여기서는 빠진 값만 보고, 값의 범위는 DayStats·ChoiceRequest·PracticeRequest가 확인한다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
@RequestBodyRule(maxBytes = 1_500_000, invalid = ErrorCode.INVALID_ACTIVITY)
public class ActivitySyncRequest {

    private List<Day> days;
    private List<Choice> choices;
    private List<Practice> practices;

    public ActivityRequest toActivityRequest(Instant now) {
        requireList(days, ActivityRequest.MAX_DAYS);
        requireList(choices, ActivityRequest.MAX_CHOICES);
        requireList(practices, ActivityRequest.MAX_PRACTICES);
        List<DayStats> dayStatsList = new ArrayList<>();
        for (Day day : days) {
            DayStats dayStats = day.toDayStats();
            dayStatsList.add(dayStats);
        }
        List<ChoiceRequest> choiceRequests = new ArrayList<>();
        for (Choice choice : choices) {
            ChoiceRequest choiceRequest = choice.toChoiceRequest(now);
            choiceRequests.add(choiceRequest);
        }
        List<PracticeRequest> practiceRequests = new ArrayList<>();
        for (Practice practice : practices) {
            PracticeRequest practiceRequest = practice.toPracticeRequest();
            practiceRequests.add(practiceRequest);
        }
        return ActivityRequest.of(dayStatsList, choiceRequests, practiceRequests, now);
    }

    private static void requireList(List<?> values, int maxSize) {
        if (values == null || values.size() > maxSize || values.contains(null)) {
            throw invalid();
        }
    }

    private static void requireSent(Object... values) {
        for (Object value : values) {
            if (value == null) {
                throw invalid();
            }
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.INVALID_ACTIVITY);
    }

    /** 하루 활동 숫자 */
    @Getter
    @NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
    static class Day {

        private LocalDate date;
        private Integer said;
        private Integer replies;
        private List<Integer> hours;
        private Map<String, Integer> words;
        private Boolean crisis;

        private DayStats toDayStats() {
            requireSent(date, said, replies, hours, words, crisis);
            requireList(hours, DayStats.HOURS_PER_DAY);
            if (words.containsValue(null)) {
                throw invalid();
            }
            return DayStats.of(date, said, replies, hours, words, crisis);
        }
    }

    /** 활동 선택 하나 */
    @Getter
    @NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
    static class Choice {

        private String kind;
        private LocalDate day;
        /** 글자, 시각(ms), null 중 하나. null은 고른 것을 비운 것이라 보내지 않은 것과 다르다 */
        private JsonNode value;
        /** 고른 시각(ms) */
        private Long at;

        private ChoiceRequest toChoiceRequest(Instant now) {
            requireSent(day, value, at);
            ChoiceKind choiceKind = ChoiceKind.find(kind).orElseThrow(ActivitySyncRequest::invalid);
            if (value.isNull()) {
                return ChoiceRequest.ofText(choiceKind, day, null, at, now);
            }
            if (value.isString()) {
                String text = value.asString();
                return ChoiceRequest.ofText(choiceKind, day, text, at, now);
            }
            if (value.isIntegralNumber() && value.canConvertToLong()) {
                long time = value.asLong();
                return ChoiceRequest.ofTime(choiceKind, day, time, at, now);
            }
            throw invalid();
        }
    }

    /** 연습 기록 하나 */
    @Getter
    @NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
    static class Practice {

        private LocalDate day;
        private String id;
        private String action;

        private PracticeRequest toPracticeRequest() {
            requireSent(day, id, action);
            return PracticeRequest.of(day, id, action);
        }
    }
}
