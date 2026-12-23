package ur.here.memory.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import ur.here.common.ai.StructuredRequest;
import ur.here.common.ai.ReasoningEffort;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.ai.AiClient;
import ur.here.common.ai.PromptText;
import ur.here.common.crypto.FieldCipher;
import ur.here.memory.controller.port.ConversationMemoryService;
import ur.here.memory.domain.ConversationMemory;
import ur.here.memory.domain.dto.CandidateBatchResult;
import ur.here.memory.domain.dto.SummaryJobResult;
import ur.here.memory.domain.dto.SummaryMessage;

/**
 * 대화 요약 작업(Next의 conversation-worker.ts). 차례인 대화 묶음을 하나씩 AI로 요약하고, 검색용 숫자를 만들어 암호화해 저장한다.
 * 묶음마다 요약 시작 → AI(트랜잭션 밖) → 저장 순서로 하고, 묶음 하나가 실패해도 다음 묶음은 계속한다.
 * 보낸 원문·받은 요약은 로그에 남기지 않는다.
 */
@Component
@RequiredArgsConstructor
public class ConversationSummaryWorker {

    /** 한 번에 요약하는 묶음 수 */
    static final int BATCH_LIMIT = 2;
    /** 묶음 하나의 AI 호출(요약 + 임베딩) 제한 시간. 처리 제한 시간 2분 안에 저장까지 끝나게 */
    static final Duration AI_TIMEOUT = Duration.ofSeconds(45);
    /** 한 번에 요약할 수 있는 원문 수와 AI 입력 글자 수(Next와 같음). 넘으면 실패로 남긴다 */
    static final int MAX_MESSAGES = 12;
    static final int MAX_INPUT_CHARS = 120_000;
    private static final int MAX_OUTPUT_TOKENS = 2048;
    private static final String RESPONSE_NAME = "conversation_summary";
    private static final Map<String, Object> RESPONSE_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of("summary", Map.of("type", "string")),
            "required", List.of("summary"),
            "additionalProperties", false);
    /** 지시문 버전. 기억마다 어떤 지시문으로 만든 요약인지 남긴다. 지시문 파일을 고치면 함께 올린다(테스트가 알려 줌) */
    static final String PROMPT_VERSION = "conversation-v1";
    /** 요약 지시문(Next와 같은 문장, 바꾸면 저장되는 요약의 성격이 바뀐다) */
    static final String INSTRUCTIONS = PromptText.load("prompts/conversation-summary.md");
    private static final Logger log = LoggerFactory.getLogger(ConversationSummaryWorker.class);

    private final ConversationMemoryService conversationMemoryService;
    private final AiClient aiClient;
    private final FieldCipher fieldCipher;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    /** 멈춘 행을 정리하고, 차례인 묶음을 하나씩 요약한다 */
    public void run() {
        if (!hasKeys()) {
            return;
        }
        // 서버가 도중에 꺼져 멈춘 마지막 시도부터 정리
        int stuck = conversationMemoryService.failStuck();
        if (stuck > 0) {
            log.info("[대화 요약] 멈춘 요약을 실패로 정리 count={}", stuck);
        }
        List<CandidateBatchResult> batches = conversationMemoryService.findDueBatches(BATCH_LIMIT);
        // 앞 묶음의 AI를 기다리는 동안 뒤 묶음의 2분이 흐르지 않게, 요약 시작은 처리 직전에 하나씩 한다
        for (CandidateBatchResult batch : batches) {
            summarize(batch.getUserId(), batch.getBatchId());
        }
    }

    /** 방금 저장한 묶음 하나를 요약한다 */
    public void runFor(UUID userId, UUID batchId) {
        if (hasKeys()) {
            summarize(userId, batchId);
        }
    }

    /** 키가 없으면 요약을 시작하기 전에 멈춘다(시작한 뒤 실패하면 다섯 번의 시도를 헛되이 쓴다) */
    private boolean hasKeys() {
        if (!aiClient.isConfigured()) {
            log.warn("[대화 요약] 건너뜀: AI 키 없음");
            return false;
        }
        if (!fieldCipher.isConfigured()) {
            log.warn("[대화 요약] 건너뜀: 암호화 키 없음");
            return false;
        }
        return true;
    }

    /** 묶음 하나: 요약 시작 → 요약 → 임베딩 → 저장. 시작한 뒤 실패하면 실패로 남겨 나중에 다시 시도하게 한다 */
    private void summarize(UUID userId, UUID batchId) {
        // 1. 요약 시작("처리 중" 표시). 짧은 트랜잭션
        Optional<SummaryJobResult> optionalJobResult;
        try {
            optionalJobResult = conversationMemoryService.claim(userId, batchId);
        } catch (RuntimeException e) {
            log.error("[대화 요약] 시작 실패 cause={}", BusinessException.causeOf(e));
            return;
        }
        // 그새 동의가 철회됐거나, 다른 곳이 시작했거나, 원문이 없어졌으면 건너뛴다
        if (optionalJobResult.isEmpty()) {
            return;
        }
        SummaryJobResult jobResult = optionalJobResult.get();
        try {
            // 2. AI 요약, 3. 임베딩. 트랜잭션 밖(잠금 없음). 둘을 합쳐 45초 안에
            Instant deadline = clock.instant().plus(AI_TIMEOUT);
            String summary = requestSummary(jobResult, deadline);
            Duration remaining = Duration.between(clock.instant(), deadline);
            float[] embedding = aiClient.embedding(summary, remaining);
            // 4. 저장. 짧은 트랜잭션. 그사이 동의 철회·2분 경과·다른 곳의 재시작이 있었으면 버린다
            String summaryModel = aiClient.summaryModel();
            boolean saved = conversationMemoryService.complete(jobResult, summary, embedding, summaryModel, PROMPT_VERSION);
            if (saved) {
                log.info("[대화 요약] 저장 완료");
            } else {
                log.info("[대화 요약] 결과 버림(제한 시간 지남 또는 동의 철회)");
            }
        } catch (RuntimeException e) {
            // AI 실패·응답 이상·원문 풀기 실패 등: 실패로 남겨 나중에 다시 시도
            log.warn("[대화 요약] 실패 cause={}", BusinessException.causeOf(e));
            failQuietly(jobResult);
        }
    }

    /** 원문을 복호화해 AI에 요약을 받는다. 요약은 앞뒤 공백을 지운 1~850자 */
    private String requestSummary(SummaryJobResult jobResult, Instant deadline) {
        // 원문을 복호화해 {context, messages} JSON으로 만든다
        MemoryCipher cipher = MemoryCipher.of(fieldCipher, jobResult.getUserId());
        ObjectNode input = jsonMapper.createObjectNode();
        // 키 순서도 Next와 같게(context 먼저)
        ArrayNode context = input.putArray("context");
        addPlain(context, jobResult.getContext(), cipher);
        ArrayNode messages = input.putArray("messages");
        addPlain(messages, jobResult.getMessages(), cipher);
        String inputJson = jsonMapper.writeValueAsString(input);
        // 비정상적으로 큰 묶음(12줄 초과 등)은 AI를 부르지 않고 실패
        boolean validSize = !jobResult.getMessages().isEmpty() && jobResult.getMessages().size() <= MAX_MESSAGES
                && inputJson.length() <= MAX_INPUT_CHARS;
        if (!validSize) {
            throw new IllegalStateException("conversation too large to summarize");
        }

        // AI에 요약을 요청한다(답은 {summary: "..."} 형식으로 강제)
        StructuredRequest request = StructuredRequest.of(RESPONSE_NAME, INSTRUCTIONS, inputJson, RESPONSE_SCHEMA,
                ReasoningEffort.LOW, MAX_OUTPUT_TOKENS);
        Duration remaining = Duration.between(clock.instant(), deadline);
        JsonNode response = aiClient.structuredResponse(request, remaining);
        // 요약이 비었거나 850자를 넘으면 실패
        JsonNode summaryNode = response.path("summary");
        if (!summaryNode.isString()) {
            throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
        }
        String summary = summaryNode.asString();
        String trimmedSummary = summary.trim();
        if (trimmedSummary.isEmpty() || summary.length() > ConversationMemory.MAX_SUMMARY_CHARS) {
            throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
        }
        return trimmedSummary;
    }

    /** 원문을 복호화해 role·content 한 줄씩 붙인다 */
    private static void addPlain(ArrayNode target, List<SummaryMessage> messages, MemoryCipher cipher) {
        for (SummaryMessage message : messages) {
            String content = cipher.decryptContent(message.getContent(), message.getContentKeyVersion());
            ObjectNode line = target.addObject();
            line.put("role", message.getRole());
            line.put("content", content);
        }
    }

    /** 실패 기록마저 못 하면 2분이 지난 뒤 다음 차례에 다시 요약한다 */
    private void failQuietly(SummaryJobResult jobResult) {
        try {
            conversationMemoryService.fail(jobResult);
        } catch (RuntimeException e) {
            log.error("[대화 요약] 실패 기록 못 함 cause={}", BusinessException.causeOf(e));
        }
    }
}
