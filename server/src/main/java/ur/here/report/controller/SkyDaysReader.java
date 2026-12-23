package ur.here.report.controller;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.report.domain.dto.DayTalkRequest;

/**
 * 하늘 고르기 요청 본문을 읽고 검사한다: 1~7일, 날짜는 겹치지 않게, 하루 4,000자·모두 28,000자까지.
 */
final class SkyDaysReader {

    private static final int MAX_DAYS = 7;
    private static final int MAX_DAY_CHARS = 4000;
    private static final int MAX_TOTAL_CHARS = 28_000;
    private static final Pattern DATE_TEXT = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    private SkyDaysReader() {
    }

    static List<DayTalkRequest> read(JsonNode body) {
        JsonNode days = body.path("days");
        if (!days.isArray() || days.isEmpty() || days.size() > MAX_DAYS) {
            throw invalid();
        }
        List<DayTalkRequest> dayTalkList = new ArrayList<>();
        Set<LocalDate> dates = new HashSet<>();
        int totalChars = 0;
        for (JsonNode day : days) {
            DayTalkRequest dayTalk = readDay(day);
            boolean firstTime = dates.add(dayTalk.getDate());
            if (!firstTime) {
                throw invalid();
            }
            if (dayTalk.getText().length() > MAX_DAY_CHARS) {
                throw new BusinessException(ErrorCode.SKY_DAY_TOO_LONG);
            }
            totalChars += dayTalk.getText().length();
            dayTalkList.add(dayTalk);
        }
        if (totalChars > MAX_TOTAL_CHARS) {
            throw new BusinessException(ErrorCode.SKY_DAYS_TOO_LONG);
        }
        return dayTalkList;
    }

    private static DayTalkRequest readDay(JsonNode day) {
        JsonNode dateNode = day.path("date");
        JsonNode textNode = day.path("text");
        if (!dateNode.isString() || !textNode.isString()) {
            throw invalid();
        }
        LocalDate date = readDate(dateNode.asString());
        String text = textNode.asString().strip();
        if (text.isEmpty()) {
            throw invalid();
        }
        return DayTalkRequest.of(date, text);
    }

    /** yyyy-MM-dd이고 실제로 있는 날짜 */
    private static LocalDate readDate(String dateText) {
        if (!DATE_TEXT.matcher(dateText).matches()) {
            throw invalid();
        }
        try {
            return LocalDate.parse(dateText);
        } catch (DateTimeException e) {
            throw invalid();
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.INVALID_SKY_DAYS);
    }
}
