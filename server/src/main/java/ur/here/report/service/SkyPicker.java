package ur.here.report.service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ur.here.common.ai.AiClient;
import ur.here.common.ai.PromptText;
import ur.here.common.ai.ReasoningEffort;
import ur.here.common.ai.StructuredRequest;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.safety.CrisisSignal;
import ur.here.report.domain.dto.DaySkyResult;
import ur.here.report.domain.dto.DayTalkRequest;
import ur.here.report.domain.enums.Sky;

/**
 * 그날 회원이 한 말을 보고 하루의 하늘을 AI가 고르게 한다. 진단이 아니며, 애매하면 비워 둔다.
 * 위기 표현이 있는 날은 AI에 보내지 않는다. 받은 말과 결과는 서버에 저장하지 않는다.
 */
@Component
@RequiredArgsConstructor
public class SkyPicker {

    private static final Duration AI_TIMEOUT = Duration.ofSeconds(45);
    private static final int MAX_OUTPUT_TOKENS = 2048;
    /** AI가 고르기 애매하다고 답하는 값 */
    private static final String UNCLEAR = "none";
    private static final String INSTRUCTIONS = PromptText.loadAsWritten("prompts/report-sky.md");

    private final AiClient aiClient;
    private final JsonMapper jsonMapper;

    /** 위기 표현이 있던 날을 먼저, AI가 고른 날을 그다음에 돌려준다. AI가 답하지 않은 날은 빠진다 */
    public List<DaySkyResult> pick(List<DayTalkRequest> dayTalkList) {
        List<DaySkyResult> daySkyList = new ArrayList<>();
        List<DayTalkRequest> safeDays = new ArrayList<>();
        for (DayTalkRequest dayTalk : dayTalkList) {
            if (CrisisSignal.isIn(dayTalk.getText())) {
                daySkyList.add(DaySkyResult.crisis(dayTalk.getDate()));
            } else {
                safeDays.add(dayTalk);
            }
        }
        if (!safeDays.isEmpty()) {
            List<DaySkyResult> pickedByAi = pickByAi(safeDays);
            daySkyList.addAll(pickedByAi);
        }
        return daySkyList;
    }

    private List<DaySkyResult> pickByAi(List<DayTalkRequest> safeDays) {
        if (!aiClient.isConfigured()) {
            throw new BusinessException(ErrorCode.SKY_NOT_READY);
        }
        Set<String> askedDates = new LinkedHashSet<>();
        List<Map<String, String>> inputDays = new ArrayList<>();
        for (DayTalkRequest dayTalk : safeDays) {
            String date = dayTalk.getDate().toString();
            askedDates.add(date);
            Map<String, String> inputDay = new LinkedHashMap<>();
            inputDay.put("date", date);
            inputDay.put("text", dayTalk.getText());
            inputDays.add(inputDay);
        }
        String input = jsonMapper.writeValueAsString(inputDays);
        Map<String, Object> schema = schemaFor(askedDates);
        StructuredRequest request = StructuredRequest.forWaitingMember("report_sky", INSTRUCTIONS, input, schema,
                ReasoningEffort.LOW, MAX_OUTPUT_TOKENS);
        JsonNode answer = ask(request);
        return readAnswer(answer, askedDates);
    }

    private JsonNode ask(StructuredRequest request) {
        try {
            return aiClient.structuredResponse(request, AI_TIMEOUT);
        } catch (BusinessException e) {
            switch (e.getErrorCode()) {
                case AI_TIMEOUT -> throw new BusinessException(ErrorCode.SKY_TIMEOUT, e);
                case AI_INVALID_RESPONSE, AI_CONNECTION_FAILED, AI_REQUEST_REJECTED ->
                        throw new BusinessException(ErrorCode.SKY_FAILED, e);
                default -> throw e;
            }
        }
    }

    /** 묻지 않은 날짜, 겹친 날짜, 모르는 값은 버린다 */
    private static List<DaySkyResult> readAnswer(JsonNode answer, Set<String> askedDates) {
        JsonNode days = answer.path("days");
        if (!days.isArray()) {
            throw new BusinessException(ErrorCode.SKY_FAILED);
        }
        List<DaySkyResult> daySkyList = new ArrayList<>();
        Set<String> remainingDates = new HashSet<>(askedDates);
        for (JsonNode day : days) {
            String dateText = day.path("date").asString("");
            JsonNode crisis = day.path("crisis");
            String skyValue = day.path("sky").asString("");
            Optional<Sky> sky = Sky.find(skyValue);
            boolean knownSky = sky.isPresent() || UNCLEAR.equals(skyValue);
            if (!crisis.isBoolean() || !knownSky || !remainingDates.remove(dateText)) {
                continue;
            }
            LocalDate date = LocalDate.parse(dateText);
            DaySkyResult daySky = crisis.asBoolean() ? DaySkyResult.crisis(date) : DaySkyResult.of(date, sky);
            daySkyList.add(daySky);
        }
        return daySkyList;
    }

    /** 답 형식. 위기인지 먼저 판단하고 하늘을 고르도록 crisis를 sky보다 앞에 둔다 */
    private static Map<String, Object> schemaFor(Set<String> askedDates) {
        List<String> skyValues = new ArrayList<>();
        for (Sky sky : Sky.values()) {
            skyValues.add(sky.value());
        }
        skyValues.add(UNCLEAR);

        Map<String, Object> dayProperties = new LinkedHashMap<>();
        dayProperties.put("date", Map.of("type", "string", "enum", List.copyOf(askedDates)));
        dayProperties.put("crisis", Map.of("type", "boolean",
                "description", "자살·자해처럼 스스로를 해칠 수 있는 이야기나 지금 위험한 상황이 있으면 true"));
        dayProperties.put("sky", Map.of("type", "string", "enum", skyValues, "description", "그날 하늘. 고르기 애매하면 none"));

        Map<String, Object> daySchema = Map.of(
                "type", "object",
                "properties", dayProperties,
                "required", List.of("date", "crisis", "sky"),
                "additionalProperties", false);
        return Map.of(
                "type", "object",
                "properties", Map.of("days", Map.of("type", "array", "items", daySchema)),
                "required", List.of("days"),
                "additionalProperties", false);
    }
}
