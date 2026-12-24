package ur.here.chat.service.reply;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import ur.here.chat.controller.port.ChatService;
import ur.here.chat.domain.ActiveTalk;
import ur.here.chat.domain.ChatMessage;
import ur.here.chat.domain.ConversationMode;
import ur.here.chat.domain.context.CompanionPrompt;
import ur.here.chat.domain.context.ConversationContext;
import ur.here.chat.domain.context.PromptOptions;
import ur.here.chat.domain.reply.ReplyRequest;
import ur.here.chat.domain.reply.ReplyResult;
import ur.here.chat.domain.search.Citations;
import ur.here.chat.domain.search.SearchQuery;
import ur.here.chat.domain.search.SourceRequest;
import ur.here.chat.domain.search.WebSearchResult;
import ur.here.chat.domain.search.WebSource;
import ur.here.chat.service.Deadline;
import ur.here.chat.service.context.CompanionPromptBuilder;
import ur.here.chat.service.context.CompanionPrompts;
import ur.here.chat.service.context.ConversationContextLoader;
import ur.here.chat.service.search.ReplySearcher;
import ur.here.common.ai.AiClient;
import ur.here.common.ai.AiReplyRequest;
import ur.here.common.ai.ReasoningEffort;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.exception.ReplyFailedException;
import ur.here.common.safety.CrisisSignal;
import ur.here.member.controller.port.MemberService;
import ur.here.member.domain.dto.CompanionProfile;
import ur.here.memory.controller.port.MemoryConsentGate;

/**
 * 고양이의 답을 만든다: 참고할 자료 모으기 → AI에 답 요청 → (AI가 원하면) 웹 검색 뒤 다시 요청 → 출처 정리.
 * 글과 음성이 함께 쓴다. 실패는 모두 위기 여부가 붙은 ReplyFailedException으로 던진다.
 */
@Component
@RequiredArgsConstructor
public class ReplyMaker {

    /** 이보다 짧은 화제는 앞선 대화까지 함께 보여 준다 */
    private static final int MIN_TOPIC_MESSAGES = 3;
    private static final int MAX_CITATION_CHARS = AiReply.MAX_TEXT_CHARS / 2;

    private final ConversationContextLoader conversationContextLoader;
    private final CompanionPromptBuilder companionPromptBuilder;
    private final ReplySearcher replySearcher;
    private final MemberService memberService;
    private final MemoryConsentGate memoryConsentGate;
    private final AiClient aiClient;
    private final JsonMapper jsonMapper;

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public ReplyResult reply(ReplyRequest request) {
        Deadline deadline = Deadline.after(ChatService.REPLY_TIMEOUT);
        // 전체 45초 제한. 넘으면 진행 중인 작업을 취소하고 시간 초과로 응답
        Future<ReplyResult> replying = executor.submit(() -> makeReply(request, deadline));
        try {
            return deadline.await(replying);
        } catch (RuntimeException e) {
            BusinessException cause = failureOf(e, deadline);
            boolean crisis = request.getActiveTalk().hasCrisis();
            throw new ReplyFailedException(cause, crisis);
        }
    }

    private static BusinessException failureOf(RuntimeException e, Deadline deadline) {
        if (deadline.remaining().isZero()) {
            return new BusinessException(ErrorCode.AI_TIMEOUT, e);
        }
        return BusinessException.orElse(e, ErrorCode.AI_CONNECTION_FAILED);
    }

    private ReplyResult makeReply(ReplyRequest request, Deadline deadline) {
        if (!aiClient.isConfigured()) {
            throw new BusinessException(ErrorCode.AI_KEY_MISSING);
        }
        ActiveTalk activeTalk = request.getActiveTalk();
        ConversationContext context = loadContext(request);
        List<ChatMessage> replyMessages = selectReplyMessages(activeTalk, context);
        CompanionPrompt prompt = buildPrompt(request, context, replyMessages);
        // 답하기 직전에 다시 짚어 주는 안내. 위기 때는 위기 지시문만 따르게 붙이지 않는다
        Optional<String> reminder = activeTalk.hasCrisis() ? Optional.empty() : prompt.getReminder();
        ArrayNode input = inputOf(replyMessages, reminder);

        String latestText = activeTalk.latest().getContent();
        if (CrisisSignal.isIn(latestText)) {
            return replyWithoutSearch(request, prompt.getInstructions(), input, deadline);
        }
        return replyWithSearch(request, prompt.getInstructions(), input, deadline);
    }

    /** 위기 표현에는 검색 없이 바로 답한다 */
    private ReplyResult replyWithoutSearch(ReplyRequest request, String instructions, ArrayNode input, Deadline deadline) {
        AiReplyRequest aiReplyRequest = AiReplyRequest.builder()
                .instructions(instructions)
                .input(input)
                .toolAllowed(false)
                .effort(effortOf(request.getMode()))
                .build();
        AiReply aiReply = ask(aiReplyRequest, deadline);
        return finishWithoutSearch(aiReply, request);
    }

    /** AI가 검색을 요청하면 검색 결과를 붙여 한 번 더 묻는다. 요청하지 않으면 첫 답을 그대로 쓴다 */
    private ReplyResult replyWithSearch(ReplyRequest request, String instructions, ArrayNode input, Deadline deadline) {
        String searchInstructions = instructions + CompanionPrompts.WEB_SEARCH_INSTRUCTIONS;
        AiReplyRequest firstRequest = AiReplyRequest.builder()
                .instructions(searchInstructions)
                .input(input)
                .tools(List.of(ReplySearcher.TOOL))
                .toolAllowed(true)
                .effort(effortOf(request.getMode()))
                .build();
        AiReply firstReply = ask(firstRequest, deadline);
        if (firstReply.getSearchCalls().isEmpty()) {
            return finishWithoutSearch(firstReply, request);
        }

        boolean sourceRequested = isSourceRequested(request);
        ArrayNode searchedInput = input.deepCopy();
        WebSearchResult searchResult = runSearchCalls(firstReply, searchedInput, request);
        String guidance = companionPromptBuilder.searchReplyGuidance(sourceRequested, request.getMode());
        AiReplyRequest secondRequest = AiReplyRequest.builder()
                .instructions(searchInstructions + guidance)
                .input(searchedInput)
                .tools(List.of(ReplySearcher.TOOL))
                .toolAllowed(false)
                .effort(effortOf(request.getMode()))
                .build();
        AiReply secondReply = ask(secondRequest, deadline);
        if (secondReply.getText().isEmpty()) {
            throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
        }
        // AI가 옮겨 적은 출처는 지우고, 확인한 출처만 다시 붙인다
        String text = Citations.removeFrom(secondReply.getText());
        return finish(text, searchResult.getSources(), request);
    }

    /** 회원이 달라고 하지 않은 출처를 AI가 적었으면 지운다 */
    private static ReplyResult finishWithoutSearch(AiReply aiReply, ReplyRequest request) {
        String text = aiReply.getText();
        if (!isSourceRequested(request) && Citations.isIn(text)) {
            text = Citations.removeFrom(text);
        }
        return finish(text, List.of(), request);
    }

    private static boolean isSourceRequested(ReplyRequest request) {
        String latestText = request.getActiveTalk().latest().getContent();
        return SourceRequest.isIn(latestText);
    }

    /** 기억 기능이 꺼진 서버는 참고할 자료 없이 답한다 */
    private ConversationContext loadContext(ReplyRequest request) {
        if (!memoryConsentGate.isMemoryEnabled()) {
            return ConversationContext.empty();
        }
        List<ChatMessage> messages = request.getActiveTalk().messagesToAnswer();
        return conversationContextLoader.load(request.getUserId(), messages, request.getPendingTurns());
    }

    /** 화제가 바뀌었으면 바뀐 뒤의 대화만 AI에 보낸다. 위기 표현이 있었으면 줄이지 않는다 */
    private static List<ChatMessage> selectReplyMessages(ActiveTalk activeTalk, ConversationContext context) {
        List<ChatMessage> messages = activeTalk.messagesToAnswer();
        int topicMessages = context.getAnalysis().getActiveTurns();
        boolean topicChanged = topicMessages >= MIN_TOPIC_MESSAGES && topicMessages < messages.size();
        if (activeTalk.hasCrisis() || !topicChanged) {
            return messages;
        }
        int topicStart = messages.size() - topicMessages;
        boolean startedByUser = messages.get(topicStart).isUser();
        return startedByUser ? messages.subList(topicStart, messages.size()) : messages;
    }

    private CompanionPrompt buildPrompt(ReplyRequest request, ConversationContext context, List<ChatMessage> replyMessages) {
        ActiveTalk activeTalk = request.getActiveTalk();
        CompanionProfile companionProfile = memberService.findCompanionProfile(request.getUserId());
        PromptOptions promptOptions = PromptOptions.builder()
                .mode(request.getMode())
                .recentMessages(replyMessages)
                .previousMessages(activeTalk.getPreviousMessages())
                .minutesSincePrevious(activeTalk.getMinutesSincePrevious())
                .build();
        return companionPromptBuilder.build(companionProfile, context, promptOptions);
    }

    private ArrayNode inputOf(List<ChatMessage> messages, Optional<String> reminder) {
        ArrayNode input = jsonMapper.createArrayNode();
        ChatMessage latest = messages.getLast();
        for (ChatMessage message : messages.subList(0, messages.size() - 1)) {
            addMessage(input, message);
        }
        reminder.ifPresent(text -> addItem(input, "developer", text));
        addMessage(input, latest);
        return input;
    }

    private static void addMessage(ArrayNode input, ChatMessage message) {
        String role = message.isUser() ? "user" : "assistant";
        addItem(input, role, message.getContent());
    }

    private static void addItem(ArrayNode input, String role, String content) {
        ObjectNode item = input.addObject();
        item.put("role", role);
        item.put("content", content);
    }

    private AiReply ask(AiReplyRequest aiReplyRequest, Deadline deadline) {
        JsonNode response = aiClient.reply(aiReplyRequest, deadline.remaining());
        return AiReply.read(response, aiReplyRequest.isToolAllowed());
    }

    /** 검색은 한 번만 한다. 받은 항목과 결과를 input 뒤에 이어 붙여야 AI가 이어서 답할 수 있다(제공사에 저장하지 않으므로) */
    private WebSearchResult runSearchCalls(AiReply aiReply, ArrayNode input, ReplyRequest request) {
        boolean sourceRequested = isSourceRequested(request);
        for (JsonNode item : aiReply.getOutput()) {
            input.add(item);
        }
        // 검색은 한 번만 실제로 하고, 나머지 호출에는 '쓸 수 없음' 결과를 돌려준다
        WebSearchResult doneResult = null;
        for (Map.Entry<String, String> call : aiReply.getSearchCalls().entrySet()) {
            WebSearchResult callResult = WebSearchResult.unavailable();
            Optional<SearchQuery> searchQuery = replySearcher.findQuery(call.getValue());
            if (doneResult == null && searchQuery.isPresent()) {
                callResult = replySearcher.search(request.getUserId(), searchQuery.get(), sourceRequested);
                doneResult = callResult;
            }
            addSearchOutput(input, call.getKey(), callResult);
        }
        return doneResult == null ? WebSearchResult.unavailable() : doneResult;
    }

    private void addSearchOutput(ArrayNode input, String callId, WebSearchResult searchResult) {
        ObjectNode result = jsonMapper.createObjectNode();
        result.put("available", searchResult.isAvailable());
        result.put("text", searchResult.getText());
        ArrayNode sources = result.putArray("sources");
        for (WebSource source : searchResult.getSources()) {
            ObjectNode sourceNode = sources.addObject();
            sourceNode.put("title", source.getTitle());
            sourceNode.put("url", source.getUrl());
        }
        ObjectNode item = input.addObject();
        item.put("type", "function_call_output");
        item.put("call_id", callId);
        String resultJson = jsonMapper.writeValueAsString(result);
        item.put("output", resultJson);
    }

    /** 확인한 출처를 붙여 마무리한다. 음성은 주소를 읽지 않게 답에 적지 않는다 */
    private static ReplyResult finish(String text, List<WebSource> sources, ReplyRequest request) {
        boolean voice = request.getMode() == ConversationMode.VOICE;
        if (text.isEmpty() && (voice || sources.isEmpty())) {
            throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
        }
        boolean crisis = request.getActiveTalk().hasCrisis();
        String citations = voice ? "" : citationsFor(sources, text);
        int maxTextChars = AiReply.MAX_TEXT_CHARS - citations.length();
        String shortText = text.substring(0, Math.min(text.length(), maxTextChars));
        String replyText = (shortText + citations).strip();
        return ReplyResult.of(replyText, crisis, sources);
    }

    private static String citationsFor(List<WebSource> sources, String text) {
        String citations = Citations.format(sources, text);
        if (citations.length() <= MAX_CITATION_CHARS) {
            return citations;
        }
        List<WebSource> firstSource = sources.subList(0, 1);
        return Citations.format(firstSource, "");
    }

    private static ReasoningEffort effortOf(ConversationMode mode) {
        return mode == ConversationMode.VOICE ? ReasoningEffort.LOW : ReasoningEffort.MEDIUM;
    }
}
