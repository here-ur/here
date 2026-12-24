package ur.here.report.controller.request;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.request.RequestBodyRule;
import ur.here.report.domain.dto.DayTalkRequest;

/** 하늘을 고를 날들. 일주일 치 말을 담을 수 있는 크기까지 받는다 */
@Getter
@NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
@RequestBodyRule(maxBytes = 128 * 1024, invalid = ErrorCode.INVALID_SKY_DAYS)
public class ReportSkyRequest {

    private static final int MAX_DAYS = 7;
    private static final int MAX_DAY_CHARS = 4000;
    private static final int MAX_TOTAL_CHARS = 28_000;

    private List<Day> days;

    /** 1~7일, 같은 날짜는 한 번만. 하루와 전체 글자 수 한도를 넘으면 거절한다 */
    public List<DayTalkRequest> toDayTalks() {
        if (days == null || days.isEmpty() || days.size() > MAX_DAYS) {
            throw invalid();
        }
        List<DayTalkRequest> dayTalks = new ArrayList<>();
        Set<LocalDate> dates = new HashSet<>();
        int totalChars = 0;
        for (Day day : days) {
            if (day == null) {
                throw invalid();
            }
            DayTalkRequest dayTalk = day.toDayTalk();
            boolean firstTime = dates.add(dayTalk.getDate());
            if (!firstTime) {
                throw invalid();
            }
            totalChars += dayTalk.getText().length();
            dayTalks.add(dayTalk);
        }
        if (totalChars > MAX_TOTAL_CHARS) {
            throw new BusinessException(ErrorCode.SKY_DAYS_TOO_LONG);
        }
        return dayTalks;
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.INVALID_SKY_DAYS);
    }

    @Getter
    @NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
    static class Day {

        private LocalDate date;
        private String text;

        private DayTalkRequest toDayTalk() {
            if (date == null || text == null || text.isBlank()) {
                throw invalid();
            }
            String trimmed = text.strip();
            if (trimmed.length() > MAX_DAY_CHARS) {
                throw new BusinessException(ErrorCode.SKY_DAY_TOO_LONG);
            }
            return DayTalkRequest.of(date, trimmed);
        }
    }
}
