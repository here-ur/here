package ur.here.chat.service.context;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ur.here.chat.domain.ChatMessage;
import ur.here.chat.domain.context.AnalyzedStyle;
import ur.here.chat.domain.context.AnalyzedTurn;
import ur.here.chat.domain.context.TurnAnalysis;
import ur.here.chat.domain.context.TurnCue;
import ur.here.common.ai.AiClient;
import ur.here.common.ai.PromptText;
import ur.here.common.ai.ReasoningEffort;
import ur.here.common.ai.StructuredRequest;

/**
 * 방금 한 말이 어떤 말인지 AI에게 물어 본다. 답은 실제 대화와 맞는 것만 남긴다.
 */
@Component
@RequiredArgsConstructor
class TurnAnalyzer {

    static final String INSTRUCTIONS = PromptText.load("prompts/turn-analysis.md");
    /** 지시문을 바꾸면 올린다 */
    static final String PROMPT_VERSION = "turn-analysis-v1";
    private static final String RESPONSE_NAME = "backend_context";
    private static final int MAX_OUTPUT_TOKENS = 4096;
    private static final int MAX_FOLLOW_UPS = 2;
    private static final int MAX_TEXT_CHARS = 240;
    /** 추론 없이도 분석이 정확한 모델 */
    private static final String MODEL_WITHOUT_REASONING = "openai/gpt-6-luna";
    private static final Map<String, Object> RESPONSE_SCHEMA = responseSchema();

    private final AiClient aiClient;
    private final JsonMapper jsonMapper;

    /** messages의 마지막은 방금 회원이 한 말이다. 답을 받지 못하거나 형식이 다르면 예외 */
    TurnAnalysis analyze(List<ChatMessage> messages, Duration timeout) {
        List<ChatMessage> analyzedMessages = TurnAnalysis.analyzedPart(messages);
        String input = inputOf(analyzedMessages);
        String summaryModel = aiClient.summaryModel();
        boolean reasoningSkipped = MODEL_WITHOUT_REASONING.equals(summaryModel);
        ReasoningEffort reasoningEffort = reasoningSkipped ? ReasoningEffort.NONE : ReasoningEffort.LOW;
        StructuredRequest request = StructuredRequest.withoutRetry(RESPONSE_NAME, INSTRUCTIONS, input, RESPONSE_SCHEMA,
                reasoningEffort, MAX_OUTPUT_TOKENS);
        JsonNode answer = aiClient.structuredResponse(request, timeout);
        AnalyzedTurn analyzedTurn = readAnswer(answer);
        return TurnAnalysis.verified(analyzedTurn, messages);
    }

    private String inputOf(List<ChatMessage> analyzedMessages) {
        List<Map<String, String>> inputMessages = new ArrayList<>();
        for (ChatMessage message : analyzedMessages) {
            Map<String, String> inputMessage = new LinkedHashMap<>();
            inputMessage.put("role", message.isUser() ? "user" : "assistant");
            inputMessage.put("content", message.getContent());
            inputMessages.add(inputMessage);
        }
        return jsonMapper.writeValueAsString(Map.of("messages", inputMessages));
    }

    static AnalyzedTurn readAnswer(JsonNode answer) {
        JsonNode toneGuidance = answer.path("tone_guidance");
        boolean validTone = toneGuidance.isString() && toneGuidance.asString().length() <= MAX_TEXT_CHARS;
        if (!validTone || !answer.path("evidence").isString()) {
            throw invalidAnswer();
        }
        String turnCueCode = textOf(answer, "turn_cue");
        String turnStyleCode = textOf(answer, "turn_style");
        Optional<TurnCue> turnCue = TurnCue.find(turnCueCode);
        Optional<AnalyzedStyle> style = AnalyzedStyle.find(turnStyleCode);
        List<String> followUpQuestions = readFollowUps(answer.path("follow_up_questions"));
        return AnalyzedTurn.builder()
                .newTopic(isTrue(answer, "new_topic"))
                .experienceAsked(isTrue(answer, "asks_experience"))
                .topicBreak(textOf(answer, "topic_break"))
                .openDetail(textOf(answer, "open_detail"))
                .motiveDiscussed(isTrue(answer, "motive_discussed"))
                .questionSkipped(isTrue(answer, "skipped_question"))
                .turnCue(turnCue)
                .previousWit(isTrue(answer, "previous_wit"))
                .style(style)
                .nextSubject(textOf(answer, "next_subject"))
                .toneGuidance(toneGuidance.asString())
                .evidence(textOf(answer, "evidence"))
                .followUpQuestions(followUpQuestions)
                .build();
    }

    private static List<String> readFollowUps(JsonNode questionNodes) {
        if (!questionNodes.isArray() || questionNodes.size() > MAX_FOLLOW_UPS) {
            throw invalidAnswer();
        }
        List<String> questions = new ArrayList<>();
        for (JsonNode questionNode : questionNodes) {
            String question = questionNode.isString() ? questionNode.asString() : "";
            if (question.isBlank() || question.length() > MAX_TEXT_CHARS) {
                throw invalidAnswer();
            }
            questions.add(question);
        }
        return List.copyOf(questions);
    }

    private static boolean isTrue(JsonNode answer, String field) {
        JsonNode value = answer.path(field);
        return value.isBoolean() && value.asBoolean();
    }

    private static String textOf(JsonNode answer, String field) {
        JsonNode value = answer.path(field);
        return value.isString() ? value.asString() : "";
    }

    private static IllegalStateException invalidAnswer() {
        return new IllegalStateException("invalid turn analysis");
    }

    private static Map<String, Object> responseSchema() {
        Map<String, Object> text = Map.of("type", "string");
        Map<String, Object> flag = Map.of("type", "boolean");
        List<String> cueCodes = Stream.of(TurnCue.values()).map(TurnCue::getCode).toList();
        List<String> cueCodesWithNone = new ArrayList<>(cueCodes);
        cueCodesWithNone.add("none");
        List<String> styleCodes = Stream.of(AnalyzedStyle.values()).map(AnalyzedStyle::getCode).toList();

        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("new_topic", flag);
        properties.put("asks_experience", flag);
        properties.put("topic_break", text);
        properties.put("open_detail", text);
        properties.put("motive_discussed", flag);
        properties.put("skipped_question", flag);
        properties.put("turn_cue", Map.of("type", "string", "enum", cueCodesWithNone));
        properties.put("previous_wit", flag);
        properties.put("turn_style", Map.of("type", "string", "enum", styleCodes));
        properties.put("next_subject", text);
        properties.put("tone_guidance", text);
        properties.put("evidence", text);
        properties.put("follow_up_questions", Map.of("type", "array", "items", text));
        return Map.of(
                "type", "object",
                "properties", properties,
                "required", List.copyOf(properties.keySet()),
                "additionalProperties", false);
    }
}
