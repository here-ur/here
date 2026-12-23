package ur.here.memory.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
import ur.here.common.ai.AiClient;
import ur.here.common.ai.PromptText;
import ur.here.common.ai.ReasoningEffort;
import ur.here.common.ai.StructuredRequest;
import ur.here.common.crypto.FieldCipher;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.controller.port.MemoryOrganizeService;
import ur.here.memory.domain.ConversationMemory;
import ur.here.memory.domain.MemoryOrganizePlan;
import ur.here.memory.domain.MergeGroup;
import ur.here.memory.domain.dto.MemoryOrganizeJobResult;
import ur.here.memory.domain.dto.SummaryMessage;
import ur.here.memory.domain.enums.SummaryTable;

/**
 * 기억 정리 작업(Next의 context-maintenance.ts). 정리할 회원을 하나씩 선점해 AI에 정리 계획을 받고(합치기, 버리기, 대화 요약 다시 쓰기),
 * 합친 요약의 임베딩을 만들어 저장한다. 회원마다 시작 → AI(트랜잭션 밖) → 저장 순서이고, 한 회원이 실패해도 다음 회원은 계속한다.
 * 보낸 원문·받은 요약은 로그에 남기지 않는다.
 */
@Component
@RequiredArgsConstructor
public class MemoryOrganizeWorker {

    /** 한 번에 정리하는 회원 수 */
    static final int MEMBER_LIMIT = 2;
    /** 회원 한 명의 AI 호출(정리 계획 + 임베딩들) 제한 시간. 처리 제한 시간 2분 안에 저장까지 끝나게 */
    static final Duration AI_TIMEOUT = Duration.ofSeconds(45);
    /** AI에 보내는 자료 한도(Next와 같음). 넘으면 실패로 남긴다 */
    static final int MAX_MEMORIES = 30;
    static final int MAX_MESSAGES = 24;
    static final int MAX_INPUT_CHARS = 220_000;
    private static final int MAX_OUTPUT_TOKENS = 4096;
    private static final String RESPONSE_NAME = "backend_context";
    /** 지시문 버전. 합친 기억에 어떤 지시문으로 만든 요약인지 남긴다. 지시문 파일을 고치면 함께 올린다(테스트가 알려 줌) */
    static final String PROMPT_VERSION = "context-merge-v1";
    /** 정리 지시문(Next와 같은 문장) */
    static final String INSTRUCTIONS = PromptText.load("prompts/context-maintenance.md");
    private static final Map<String, Object> RESPONSE_SCHEMA = responseSchema();
    private static final Logger log = LoggerFactory.getLogger(MemoryOrganizeWorker.class);

    private final MemoryOrganizeService memoryOrganizeService;
    private final AiClient aiClient;
    private final FieldCipher fieldCipher;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    /** 오래된 작업 기록을 지우고, 정리할 회원을 하나씩 정리한다 */
    public void run() {
        // 키가 없으면 시작하기 전에 멈춘다(시작한 뒤 실패하면 오늘 실패 횟수만 쓴다)
        if (!aiClient.isConfigured()) {
            log.warn("[기억 정리] 건너뜀: AI 키 없음");
            return;
        }
        if (!fieldCipher.isConfigured()) {
            log.warn("[기억 정리] 건너뜀: 암호화 키 없음");
            return;
        }
        int deleted = memoryOrganizeService.deleteOldRuns();
        if (deleted > 0) {
            log.info("[기억 정리] 오래된 작업 기록 삭제 count={}", deleted);
        }
        List<UUID> memberIdList = memoryOrganizeService.findDueMembers(MEMBER_LIMIT);
        // 앞 회원의 AI를 기다리는 동안 뒤 회원의 2분이 흐르지 않게, 시작은 처리 직전에 하나씩 한다
        for (UUID memberId : memberIdList) {
            maintain(memberId);
        }
    }

    /** 회원 한 명: 정리 시작 → AI 정리 계획 → 합친 요약 임베딩 → 저장. 시작한 뒤 실패하면 실패로 남긴다 */
    private void maintain(UUID userId) {
        // 1. 정리 시작(작업 기록, 재료 읽기). 짧은 트랜잭션
        Optional<MemoryOrganizeJobResult> optionalJobResult;
        try {
            optionalJobResult = memoryOrganizeService.claim(userId);
        } catch (RuntimeException e) {
            log.error("[기억 정리] 시작 실패 cause={}", BusinessException.causeOf(e));
            return;
        }
        // 그새 동의가 철회됐거나, 다른 곳이 시작했거나, 오늘 실패가 다 찼으면 건너뛴다
        if (optionalJobResult.isEmpty()) {
            return;
        }
        MemoryOrganizeJobResult jobResult = optionalJobResult.get();
        try {
            // 2. AI 정리 계획, 3. 합친 요약 임베딩. 트랜잭션 밖(잠금 없음). 모두 합쳐 45초 안에
            Instant deadline = clock.instant().plus(AI_TIMEOUT);
            MemoryOrganizePlan plan = requestPlan(jobResult, deadline);
            MemoryOrganizePlan embeddedPlan = withEmbeddings(plan, deadline);
            // 4. 저장. 짧은 트랜잭션. 그사이 바뀐 게 있으면 통째로 버린다
            String summaryModel = aiClient.summaryModel();
            boolean saved = memoryOrganizeService.complete(jobResult, embeddedPlan, summaryModel, PROMPT_VERSION);
            if (saved) {
                log.info("[기억 정리] 저장 완료 merged={} discarded={}", embeddedPlan.getGroups().size(), embeddedPlan.getDiscards().size());
            } else {
                log.info("[기억 정리] 결과 버림(제한 시간 지남, 동의 철회, 그사이 기억·대화 요약 변경)");
            }
        } catch (RuntimeException e) {
            // AI 실패·응답 이상·규칙 위반·원문 풀기 실패 등: 실패로 남김(오늘 3번까지)
            log.warn("[기억 정리] 실패 cause={}", BusinessException.causeOf(e));
            failQuietly(jobResult);
        }
    }

    /** 원문을 복호화해 AI에 정리 계획을 받는다. 보여 줄 기억도 새 대화도 없으면 AI를 부르지 않고 대화 요약을 그대로 둔다 */
    private MemoryOrganizePlan requestPlan(MemoryOrganizeJobResult jobResult, Instant deadline) {
        MemoryCipher cipher = MemoryCipher.of(fieldCipher, jobResult.getUserId());
        String chatSummary = cipher.decryptSummary(SummaryTable.CHAT_CONTEXT_STATE, jobResult.getChatSummary(), jobResult.getChatSummaryKeyVersion());
        if (jobResult.getMemories().isEmpty() && jobResult.getMessages().isEmpty()) {
            return MemoryOrganizePlan.keep(chatSummary);
        }

        // {nightly, memories, messages, chat_summary} JSON (키 순서도 Next와 같게)
        ObjectNode input = jsonMapper.createObjectNode();
        input.put("nightly", true);
        ArrayNode memories = input.putArray("memories");
        for (ConversationMemory memory : jobResult.getMemories()) {
            String summary = cipher.decryptSummary(SummaryTable.CONVERSATION_MEMORIES, memory.getSummary(), memory.getSummaryKeyVersion());
            ObjectNode item = memories.addObject();
            item.put("id", memory.getId().toString());
            item.put("summary", summary);
            item.put("created_at", memory.getCreatedAt().toString());
            item.put("updated_at", memory.getUpdatedAt().toString());
        }
        ArrayNode messages = input.putArray("messages");
        for (SummaryMessage message : jobResult.getMessages()) {
            String content = cipher.decryptContent(message.getContent(), message.getContentKeyVersion());
            ObjectNode item = messages.addObject();
            item.put("role", message.getRole());
            item.put("content", content);
            item.put("at", message.getCreatedAt().toString());
        }
        input.put("chat_summary", chatSummary);
        String inputJson = jsonMapper.writeValueAsString(input);
        // 비정상적으로 큰 작업은 AI를 부르지 않고 실패
        boolean validSize = jobResult.getMemories().size() <= MAX_MEMORIES && jobResult.getMessages().size() <= MAX_MESSAGES
                && inputJson.length() <= MAX_INPUT_CHARS;
        if (!validSize) {
            throw new IllegalStateException("maintenance job too large");
        }

        StructuredRequest request = StructuredRequest.of(RESPONSE_NAME, INSTRUCTIONS, inputJson, RESPONSE_SCHEMA, ReasoningEffort.LOW,
                MAX_OUTPUT_TOKENS);
        Duration remaining = Duration.between(clock.instant(), deadline);
        JsonNode response = aiClient.structuredResponse(request, remaining);
        boolean hasMessages = !jobResult.getMessages().isEmpty();
        return toPlan(response, jobResult, hasMessages, chatSummary);
    }

    /** AI 답 → 계획. 규칙 검사는 MemoryOrganizePlan이 한다(보여 준 기억만, 겹치지 않게, 개수·길이) */
    private static MemoryOrganizePlan toPlan(JsonNode response, MemoryOrganizeJobResult jobResult, boolean hasMessages, String previousChatSummary) {
        JsonNode chatSummaryNode = response.path("chat_summary");
        JsonNode groupsNode = response.path("groups");
        JsonNode discardNode = response.path("discard");
        if (!chatSummaryNode.isString() || !groupsNode.isArray() || !discardNode.isArray()) {
            throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
        }
        List<MergeGroup> groups = new ArrayList<>();
        for (JsonNode group : groupsNode) {
            List<UUID> ids = new ArrayList<>();
            for (JsonNode id : group.path("ids")) {
                ids.add(MemoryOrganizePlan.parseId(id.asString("")));
            }
            String summary = group.path("summary").asString("");
            groups.add(MergeGroup.of(ids, summary));
        }
        List<String> discardIds = new ArrayList<>();
        List<String> discardReasons = new ArrayList<>();
        for (JsonNode discard : discardNode) {
            discardIds.add(discard.path("id").asString(""));
            discardReasons.add(discard.path("reason").asString(""));
        }
        String chatSummary = chatSummaryNode.asString();
        return MemoryOrganizePlan.validated(chatSummary, groups, discardIds, discardReasons, jobResult.shownIds(), true, hasMessages,
                previousChatSummary);
    }

    /** 합친 요약마다 임베딩을 하나씩 만든다(한꺼번에 몰아 요청하지 않게 차례로) */
    private MemoryOrganizePlan withEmbeddings(MemoryOrganizePlan plan, Instant deadline) {
        List<MergeGroup> embeddedGroupList = new ArrayList<>();
        for (MergeGroup group : plan.getGroups()) {
            Duration remaining = Duration.between(clock.instant(), deadline);
            float[] embedding = aiClient.embedding(group.getSummary(), remaining);
            embeddedGroupList.add(group.withEmbedding(embedding));
        }
        return plan.withGroups(embeddedGroupList);
    }

    /** 실패 기록마저 못 하면 처리 제한 시간이 지난 뒤 실패로 세어진다 */
    private void failQuietly(MemoryOrganizeJobResult jobResult) {
        try {
            memoryOrganizeService.fail(jobResult);
        } catch (RuntimeException e) {
            log.error("[기억 정리] 실패 기록 못 함 cause={}", BusinessException.causeOf(e));
        }
    }

    /** {chat_summary, groups[{ids, summary}], discard[{id, reason}]} (Next와 같은 순서·형식) */
    private static Map<String, Object> responseSchema() {
        Map<String, Object> string = Map.of("type", "string");
        Map<String, Object> group = objectSchema(entries("ids", Map.of("type", "array", "items", string), "summary", string));
        Map<String, Object> reason = Map.of("type", "string", "enum", List.of(MemoryOrganizePlan.DISCARD_REASON));
        Map<String, Object> discard = objectSchema(entries("id", string, "reason", reason));
        return objectSchema(entries("chat_summary", string, "groups", Map.of("type", "array", "items", group),
                "discard", Map.of("type", "array", "items", discard)));
    }

    private static Map<String, Object> objectSchema(Map<String, Object> properties) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", List.copyOf(properties.keySet()));
        schema.put("additionalProperties", false);
        return schema;
    }

    /** 순서를 지키는 Map(키, 값, 키, 값 ...) */
    private static Map<String, Object> entries(Object... keysAndValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }
}
