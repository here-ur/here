package ur.here.chat.service.context;

import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import ur.here.chat.domain.ChatMessage;
import ur.here.chat.domain.context.CasualOpening;
import ur.here.chat.domain.context.ConversationContext;
import ur.here.chat.domain.context.RelatedMemory;
import ur.here.chat.domain.context.TurnAnalysis;
import ur.here.chat.service.Deadline;
import ur.here.common.ai.AiClient;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.controller.port.ChatSummaryService;
import ur.here.memory.controller.port.LearnedPreferenceService;
import ur.here.memory.controller.port.MemoryService;
import ur.here.memory.domain.LearnedPreferences;
import ur.here.memory.domain.PreferenceChangeParser;
import ur.here.memory.domain.dto.MemoryResult;
import ur.here.memory.domain.dto.PendingTurnRequest;
import ur.here.memory.domain.dto.PreferenceChange;

/**
 * 답변에 참고할 자료를 모은다: 이번 말의 분석, 관련 기억, 지난 대화 요약, 대화 선호.
 * 회원이 기다리는 중이라 서로 상관없는 조회와 AI 호출은 동시에 하고, 모두 합쳐 4.5초를 넘기지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ConversationContextLoader {

    private static final Duration TIMEOUT = Duration.ofMillis(4500);
    /** 자료를 모은 뒤, 그 사이 기억이 바뀌었는지 확인하는 시간 */
    private static final Duration RECHECK_TIMEOUT = Duration.ofSeconds(1);
    private static final int MAX_QUERY_CHARS = 1500;
    private static final int MAX_MEMORY_CHARS = 902;
    private static final int MAX_MEMORIES = 5;

    private final TurnAnalyzer turnAnalyzer;
    private final AiClient aiClient;
    private final MemoryService memoryService;
    private final ChatSummaryService chatSummaryService;
    private final LearnedPreferenceService learnedPreferenceService;

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    /**
     * messages의 마지막 말에 답할 때 참고할 자료. pendingTurns는 아직 저장되지 않은 회원의 말이다.
     * 꼭 필요한 자료(기억, 요약, 선호)를 읽지 못하면 CONTEXT_UNAVAILABLE. 분석은 실패해도 없이 진행한다.
     */
    public ConversationContext load(UUID userId, List<ChatMessage> messages, List<PendingTurnRequest> pendingTurns) {
        if (messages.isEmpty() || !messages.getLast().isUser() || messages.getLast().getContent().isBlank()) {
            return ConversationContext.empty();
        }
        try {
            return loadBeforeDeadline(userId, messages, pendingTurns);
        } catch (RuntimeException e) {
            throw new BusinessException(ErrorCode.CONTEXT_UNAVAILABLE, e);
        }
    }

    private ConversationContext loadBeforeDeadline(UUID userId, List<ChatMessage> messages,
            List<PendingTurnRequest> pendingTurns) {
        Deadline deadline = Deadline.after(TIMEOUT);
        String latestText = messages.getLast().getContent();
        // 가벼운 인사에는 지난 이야기를 꺼내지 않으므로 말투 선호만 읽는다
        boolean opening = CasualOpening.isIn(latestText);
        List<Future<?>> startedTasks = new ArrayList<>();
        try {
            Future<Long> revisionTask = start(startedTasks, () -> findRevision(userId));
            long startRevision = deadline.await(revisionTask);
            Future<LearnedPreferences> preferencesTask = start(startedTasks,
                    () -> learnedPreferenceService.findPreferences(userId, pendingTurns));
            if (opening) {
                LearnedPreferences preferences = deadline.await(preferencesTask);
                return recheck(userId, startRevision, latestText, pendingTurns, TurnAnalysis.none(), List.of(), "",
                        preferences);
            }

            Future<String> summaryTask = start(startedTasks, () -> chatSummaryService.findChatSummary(userId));
            Future<List<MemoryResult>> searchTask = start(startedTasks,
                    () -> searchMemories(userId, latestText, deadline));
            Future<TurnAnalysis> analysisTask = start(startedTasks,
                    () -> turnAnalyzer.analyze(messages, deadline.remaining()));
            // 금방 끝나는 필수 조회부터 확인해, 실패했으면 AI를 기다리지 않고 알린다
            LearnedPreferences preferences = deadline.await(preferencesTask);
            String chatSummary = deadline.await(summaryTask);
            TurnAnalysis analysis = awaitAnalysis(analysisTask, deadline);

            List<Future<List<MemoryResult>>> followUpTasks = new ArrayList<>();
            for (String question : analysis.getFollowUpQuestions()) {
                followUpTasks.add(start(startedTasks, () -> searchMemories(userId, question, deadline)));
            }
            List<MemoryResult> foundMemories = new ArrayList<>(deadline.await(searchTask));
            for (Future<List<MemoryResult>> followUpTask : followUpTasks) {
                List<MemoryResult> followUpMemories = awaitFollowUp(followUpTask, deadline);
                foundMemories.addAll(followUpMemories);
            }
            List<RelatedMemory> memories = toRelatedMemories(foundMemories);
            return recheck(userId, startRevision, latestText, pendingTurns, analysis, memories, chatSummary, preferences);
        } finally {
            // 중간에 실패했으면 남은 AI 호출을 그만둔다. 끝난 작업에는 영향이 없다
            startedTasks.forEach(task -> task.cancel(true));
        }
    }

    /** 자료를 모으는 동안 기억을 지웠거나 요약이 바뀌었으면, 읽어 둔 기억은 버리고 요약과 선호를 다시 읽는다 */
    private ConversationContext recheck(UUID userId, long startRevision, String latestText,
            List<PendingTurnRequest> pendingTurns, TurnAnalysis analysis, List<RelatedMemory> memories,
            String chatSummary, LearnedPreferences preferences) {
        Deadline deadline = Deadline.after(RECHECK_TIMEOUT);
        Future<Long> revisionTask = executor.submit(() -> findRevision(userId));
        long endRevision = deadline.await(revisionTask);
        if (endRevision == startRevision) {
            LearnedPreferences currentPreferences = withLatestChange(preferences, latestText);
            return ConversationContext.of(analysis, memories, chatSummary, currentPreferences);
        }
        try {
            Future<ConversationContext> reloadTask = executor.submit(
                    () -> reload(userId, endRevision, latestText, pendingTurns, analysis));
            return deadline.await(reloadTask);
        } catch (RuntimeException e) {
            log.warn("[대화 맥락] 바뀐 기억을 다시 읽지 못해 기억 없이 답함 cause={}", BusinessException.causeOf(e));
            return ConversationContext.of(analysis, List.of(), "", LearnedPreferences.empty());
        }
    }

    private ConversationContext reload(UUID userId, long endRevision, String latestText,
            List<PendingTurnRequest> pendingTurns, TurnAnalysis analysis) {
        boolean opening = CasualOpening.isIn(latestText);
        String chatSummary = opening ? "" : chatSummaryService.findChatSummary(userId);
        LearnedPreferences preferences = learnedPreferenceService.findPreferences(userId, pendingTurns);
        if (findRevision(userId) != endRevision) {
            return ConversationContext.of(analysis, List.of(), "", LearnedPreferences.empty());
        }
        return ConversationContext.of(analysis, List.of(), chatSummary, withLatestChange(preferences, latestText));
    }

    private long findRevision(UUID userId) {
        return chatSummaryService.findRevision(userId)
                .orElseThrow(() -> new IllegalStateException("conversation consent missing"));
    }

    /** 방금 말한 선호는 저장되기 전이라도 이번 답변부터 지킨다 */
    private static LearnedPreferences withLatestChange(LearnedPreferences preferences, String latestText) {
        List<PreferenceChange> latestChanges = PreferenceChangeParser.parse(latestText);
        LearnedPreferences changed = preferences.apply(latestChanges);
        return CasualOpening.isIn(latestText) ? changed.forOpening() : changed;
    }

    private List<MemoryResult> searchMemories(UUID userId, String text, Deadline deadline) {
        String query = text.substring(0, Math.min(text.length(), MAX_QUERY_CHARS));
        float[] embedding = aiClient.embedding(query, deadline.remaining());
        return memoryService.findRelatedMemories(userId, embedding);
    }

    private static TurnAnalysis awaitAnalysis(Future<TurnAnalysis> analysisTask, Deadline deadline) {
        try {
            return deadline.await(analysisTask);
        } catch (RuntimeException e) {
            log.warn("[대화 맥락] 말을 분석하지 못해 분석 없이 답함 cause={}", BusinessException.causeOf(e));
            return TurnAnalysis.none();
        }
    }

    private static List<MemoryResult> awaitFollowUp(Future<List<MemoryResult>> followUpTask, Deadline deadline) {
        try {
            return deadline.await(followUpTask);
        } catch (RuntimeException e) {
            log.warn("[대화 맥락] 기억을 더 찾아보지 못함 cause={}", BusinessException.causeOf(e));
            return List.of();
        }
    }

    /** 같은 기억은 한 번만, 앞에서 찾은 것부터 */
    private static List<RelatedMemory> toRelatedMemories(List<MemoryResult> foundMemories) {
        Map<UUID, RelatedMemory> memoriesById = new LinkedHashMap<>();
        for (MemoryResult found : foundMemories) {
            if (found.getSummary().length() <= MAX_MEMORY_CHARS) {
                RelatedMemory memory = RelatedMemory.of(found.getSummary(), found.getCreatedAt());
                memoriesById.putIfAbsent(found.getId(), memory);
            }
        }
        return memoriesById.values().stream().limit(MAX_MEMORIES).toList();
    }

    private <T> Future<T> start(List<Future<?>> startedTasks, Callable<T> task) {
        Future<T> future = executor.submit(task);
        startedTasks.add(future);
        return future;
    }

    @PreDestroy
    void shutDown() {
        executor.shutdownNow();
    }
}
