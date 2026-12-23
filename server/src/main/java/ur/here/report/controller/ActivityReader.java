package ur.here.report.controller;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.report.domain.DayStats;
import ur.here.report.domain.dto.ActivityRequest;
import ur.here.report.domain.dto.ChoiceRequest;
import ur.here.report.domain.dto.PracticeRequest;
import ur.here.report.domain.enums.ChoiceKind;

/**
 * 활동 기록 요청 본문(JSON)을 읽는다. 하나라도 빠졌거나 형식이 다르면 전체를 같은 문구로 거절한다.
 */
final class ActivityReader {

    private static final Pattern DATE_TEXT = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    private ActivityReader() {
    }

    static ActivityRequest read(JsonNode body, Instant now) {
        List<DayStats> days = new ArrayList<>();
        for (JsonNode dayNode : readArray(body, "days", ActivityRequest.MAX_DAYS)) {
            days.add(readDay(dayNode));
        }
        List<ChoiceRequest> choices = new ArrayList<>();
        for (JsonNode choiceNode : readArray(body, "choices", ActivityRequest.MAX_CHOICES)) {
            choices.add(readChoice(choiceNode, now));
        }
        List<PracticeRequest> practices = new ArrayList<>();
        for (JsonNode practiceNode : readArray(body, "practices", ActivityRequest.MAX_PRACTICES)) {
            practices.add(readPractice(practiceNode));
        }
        return ActivityRequest.of(days, choices, practices, now);
    }

    private static DayStats readDay(JsonNode node) {
        LocalDate date = readDate(node, "date");
        int said = readCount(node.path("said"));
        int replies = readCount(node.path("replies"));
        List<Integer> hours = new ArrayList<>();
        for (JsonNode hourNode : readArray(node, "hours", DayStats.HOURS_PER_DAY)) {
            hours.add(readCount(hourNode));
        }
        Map<String, Integer> words = readWords(node.path("words"));
        JsonNode crisis = node.path("crisis");
        if (!crisis.isBoolean()) {
            throw invalid();
        }
        return DayStats.of(date, said, replies, hours, words, crisis.asBoolean());
    }

    private static Map<String, Integer> readWords(JsonNode node) {
        if (!node.isObject()) {
            throw invalid();
        }
        Map<String, Integer> words = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> word : node.properties()) {
            words.put(word.getKey(), readCount(word.getValue()));
        }
        return words;
    }

    private static ChoiceRequest readChoice(JsonNode node, Instant now) {
        ChoiceKind kind = ChoiceKind.find(readText(node, "kind")).orElseThrow(ActivityReader::invalid);
        LocalDate day = readDate(node, "day");
        long changedAt = readTime(node.path("at"));
        JsonNode value = node.path("value");
        if (value.isNumber()) {
            return ChoiceRequest.ofTime(kind, day, readTime(value), changedAt, now);
        }
        if (value.isNull()) {
            return ChoiceRequest.ofText(kind, day, null, changedAt, now);
        }
        return ChoiceRequest.ofText(kind, day, readText(node, "value"), changedAt, now);
    }

    private static PracticeRequest readPractice(JsonNode node) {
        LocalDate day = readDate(node, "day");
        return PracticeRequest.of(day, readText(node, "id"), readText(node, "action"));
    }

    private static JsonNode readArray(JsonNode node, String name, int maxSize) {
        JsonNode array = node.path(name);
        if (!array.isArray() || array.size() > maxSize) {
            throw invalid();
        }
        return array;
    }

    private static String readText(JsonNode node, String name) {
        JsonNode text = node.path(name);
        if (!text.isString()) {
            throw invalid();
        }
        return text.asString();
    }

    private static LocalDate readDate(JsonNode node, String name) {
        String dateText = readText(node, name);
        if (!DATE_TEXT.matcher(dateText).matches()) {
            throw invalid();
        }
        try {
            return LocalDate.parse(dateText);
        } catch (DateTimeParseException e) {
            throw invalid();
        }
    }

    private static int readCount(JsonNode node) {
        if (!node.isIntegralNumber() || !node.canConvertToInt()) {
            throw invalid();
        }
        return node.asInt();
    }

    private static long readTime(JsonNode node) {
        if (!node.isIntegralNumber() || !node.canConvertToLong()) {
            throw invalid();
        }
        return node.asLong();
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.INVALID_ACTIVITY);
    }
}
