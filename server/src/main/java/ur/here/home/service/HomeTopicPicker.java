package ur.here.home.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ur.here.common.ai.AiClient;
import ur.here.common.ai.PromptText;
import ur.here.common.ai.ReasoningEffort;
import ur.here.common.ai.StructuredRequest;
import ur.here.common.exception.BusinessException;
import ur.here.home.domain.GreetingCandidates;
import ur.here.home.domain.GreetingDay;
import ur.here.home.domain.GreetingTopic;
import ur.here.home.domain.dto.GreetingMemory;
import ur.here.home.domain.enums.TopicCategory;
import ur.here.home.domain.enums.TopicContext;

/**
 * 기억에서 홈 인사 소재를 AI가 고르게 하고 인사말을 만든다. 실패하면 인사말 없이 넘어간다.
 * 기억이 그대로면 15분 동안 같은 결과를 다시 쓴다(홈을 열 때마다 AI를 부르지 않게). 실패한 결과도 기억해 둔다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HomeTopicPicker {

    static final Duration KEEP = Duration.ofMinutes(15);
    static final int MAX_KEPT = 256;
    private static final Duration AI_TIMEOUT = Duration.ofSeconds(20);
    private static final int MAX_OUTPUT_TOKENS = 1200;
    private static final String INSTRUCTIONS = PromptText.load("prompts/home-topic.md");
    private static final Map<String, Object> RESPONSE_SCHEMA = responseSchema();

    private final AiClient aiClient;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    /** 넣은 순서로 두어 오래된 것부터 지운다 */
    private final Map<Asked, Picked> pickedByAsked = new LinkedHashMap<>();

    /** 인사말을 고른다. 쓸 만한 기억이 없으면 비어 있다 */
    public Optional<String> pick(UUID userId, GreetingCandidates candidates, GreetingDay day) {
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        Asked asked = new Asked(userId, candidates, day);
        Instant now = clock.instant();
        Picked kept = findKept(asked);
        if (kept != null && kept.keptUntil.isAfter(now)) {
            return Optional.ofNullable(kept.headline);
        }
        Optional<String> headline = pickByAi(candidates, day);
        Picked picked = new Picked(headline.orElse(null), now.plus(KEEP));
        keep(asked, picked, now);
        return headline;
    }

    private synchronized Picked findKept(Asked asked) {
        return pickedByAsked.get(asked);
    }

    private synchronized void keep(Asked asked, Picked picked, Instant now) {
        pickedByAsked.values().removeIf(old -> !old.keptUntil.isAfter(now));
        if (pickedByAsked.size() >= MAX_KEPT) {
            Asked oldest = pickedByAsked.keySet().iterator().next();
            pickedByAsked.remove(oldest);
        }
        pickedByAsked.put(asked, picked);
    }

    private Optional<String> pickByAi(GreetingCandidates candidates, GreetingDay day) {
        if (!aiClient.isConfigured()) {
            return Optional.empty();
        }
        String input = inputOf(candidates);
        StructuredRequest request = StructuredRequest.forWaitingMember("home_topic", INSTRUCTIONS, input, RESPONSE_SCHEMA,
                ReasoningEffort.LOW, MAX_OUTPUT_TOKENS);
        try {
            JsonNode answer = aiClient.structuredResponse(request, AI_TIMEOUT);
            GreetingTopic topic = GreetingTopic.of(
                    textOf(answer, "memory_id"),
                    textOf(answer, "topic"),
                    textOf(answer, "category"),
                    textOf(answer, "context"),
                    textOf(answer, "evidence"));
            return topic.headline(candidates, day);
        } catch (RuntimeException e) {
            log.warn("[홈 인사] 소재를 고르지 못함 cause={}", BusinessException.causeOf(e));
            return Optional.empty();
        }
    }

    private String inputOf(GreetingCandidates candidates) {
        List<Map<String, String>> inputMemories = new ArrayList<>();
        for (GreetingMemory memory : candidates.getMemories()) {
            Map<String, String> inputMemory = new LinkedHashMap<>();
            inputMemory.put("id", memory.getId().toString());
            inputMemory.put("summary", memory.getSummary());
            inputMemories.add(inputMemory);
        }
        return jsonMapper.writeValueAsString(inputMemories);
    }

    /** 글자가 아니면 빈 값(소재 확인에서 걸러진다) */
    private static String textOf(JsonNode answer, String field) {
        JsonNode value = answer.path(field);
        return value.isString() ? value.asString() : "";
    }

    /** 답 형식. 고를 게 없으면 모두 빈 글자로 답하게 빈 값도 허용한다 */
    private static Map<String, Object> responseSchema() {
        List<String> categoryValues = new ArrayList<>(List.of(""));
        for (TopicCategory category : TopicCategory.values()) {
            categoryValues.add(category.value());
        }
        List<String> contextValues = new ArrayList<>(List.of(""));
        for (TopicContext context : TopicContext.values()) {
            contextValues.add(context.value());
        }
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("memory_id", Map.of("type", "string"));
        properties.put("topic", Map.of("type", "string"));
        properties.put("category", Map.of("type", "string", "enum", categoryValues));
        properties.put("context", Map.of("type", "string", "enum", contextValues));
        properties.put("evidence", Map.of("type", "string"));
        return Map.of(
                "type", "object",
                "properties", properties,
                "required", List.copyOf(properties.keySet()),
                "additionalProperties", false);
    }

    /** 같은 회원, 같은 기억, 같은 날이면 같은 결과를 쓴다 */
    @EqualsAndHashCode
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class Asked {

        private final UUID userId;
        private final GreetingCandidates candidates;
        private final GreetingDay day;
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class Picked {

        /** 인사말이 없으면 null */
        private final String headline;
        private final Instant keptUntil;
    }
}
