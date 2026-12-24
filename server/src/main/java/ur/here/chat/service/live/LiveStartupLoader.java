package ur.here.chat.service.live;

import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.chat.domain.ChatMessage;
import ur.here.chat.domain.context.ConversationContext;
import ur.here.chat.domain.context.RelatedMemory;
import ur.here.chat.domain.context.SoundAnnotation;
import ur.here.chat.domain.context.TurnAnalysis;
import ur.here.chat.domain.live.LiveStartup;
import ur.here.chat.service.Deadline;
import ur.here.common.crypto.FieldCipher;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.quota.RequestKind;
import ur.here.common.quota.RequestQuota;
import ur.here.memory.controller.port.ChatSummaryService;
import ur.here.memory.controller.port.ConversationService;
import ur.here.memory.controller.port.LearnedPreferenceService;
import ur.here.memory.controller.port.MemoryConsentGate;
import ur.here.memory.controller.port.MemoryService;
import ur.here.memory.domain.LearnedPreferences;
import ur.here.memory.domain.dto.HistoryMessageResult;
import ur.here.memory.domain.dto.MemoryResult;

/**
 * 통화를 시작할 때 음성 모델에 미리 알려 줄 자료를 모은다: 지난 대화 요약, 최근 기억, 최근 대화, 대화 선호.
 * 회원이 연결을 기다리는 중이라 요청 횟수 확인과 조회를 동시에 한다.
 */
@Component
@RequiredArgsConstructor
public class LiveStartupLoader {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final int MAX_MEMORIES = 5;
    private static final int MAX_MESSAGES = 8;
    private static final int MAX_MESSAGE_CHARS = 1000;

    private final RequestQuota requestQuota;
    private final MemoryConsentGate memoryConsentGate;
    private final FieldCipher fieldCipher;
    private final ChatSummaryService chatSummaryService;
    private final MemoryService memoryService;
    private final ConversationService conversationService;
    private final LearnedPreferenceService learnedPreferenceService;

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    /** 요청 횟수를 한 번 쓰고 자료를 모은다. 둘 다 실패하면 요청 횟수 쪽 실패를 알린다 */
    public LiveStartup load(UUID userId) {
        // 맥락은 비동기로 읽고, 그동안 요청 한도를 확인한다(한도 초과가 우선)
        Future<LiveStartup> startupTask = executor.submit(() -> loadContext(userId));
        try {
            requestQuota.use(userId, RequestKind.REALTIME);
        } catch (RuntimeException e) {
            startupTask.cancel(true);
            throw e;
        }
        try {
            return Deadline.after(TIMEOUT).await(startupTask);
        } catch (RuntimeException e) {
            throw new BusinessException(ErrorCode.VOICE_START_CONTEXT_UNAVAILABLE, e);
        }
    }

    private LiveStartup loadContext(UUID userId) {
        if (!memoryConsentGate.isMemoryEnabled()) {
            return LiveStartup.empty();
        }
        if (!fieldCipher.isConfigured()) {
            throw new BusinessException(ErrorCode.DATA_PROTECTION_UNAVAILABLE);
        }
        if (!memoryConsentGate.hasConversationConsent(userId)) {
            throw new IllegalStateException("conversation consent missing");
        }
        Deadline deadline = Deadline.after(TIMEOUT);
        List<Future<?>> startedTasks = new ArrayList<>();
        try {
            Future<String> summaryTask = start(startedTasks, () -> chatSummaryService.findChatSummary(userId));
            Future<List<MemoryResult>> memoriesTask = start(startedTasks,
                    () -> memoryService.findLatestReadyMemories(userId, MAX_MEMORIES));
            Future<List<HistoryMessageResult>> messagesTask = start(startedTasks,
                    () -> conversationService.findRecentMessages(userId, MAX_MESSAGES));
            Future<LearnedPreferences> preferencesTask = start(startedTasks,
                    () -> learnedPreferenceService.findPreferences(userId, List.of()));

            String chatSummary = deadline.await(summaryTask);
            List<MemoryResult> foundMemories = deadline.await(memoriesTask);
            List<RelatedMemory> memories = toRelatedMemories(foundMemories);
            List<HistoryMessageResult> keptMessages = deadline.await(messagesTask);
            List<ChatMessage> recentMessages = toChatMessages(keptMessages);
            LearnedPreferences preferences = deadline.await(preferencesTask);
            ConversationContext context = ConversationContext.of(
                    TurnAnalysis.none(), memories, chatSummary, preferences);
            return LiveStartup.of(context, recentMessages);
        } finally {
            // 하나라도 실패했으면 남은 조회를 그만둔다. 끝난 작업에는 영향이 없다
            startedTasks.forEach(task -> task.cancel(true));
        }
    }

    private <T> Future<T> start(List<Future<?>> startedTasks, Callable<T> task) {
        Future<T> future = executor.submit(task);
        startedTasks.add(future);
        return future;
    }

    private static List<RelatedMemory> toRelatedMemories(List<MemoryResult> memories) {
        List<RelatedMemory> relatedMemories = new ArrayList<>();
        for (MemoryResult memory : memories) {
            relatedMemories.add(RelatedMemory.of(memory.getSummary(), memory.getCreatedAt()));
        }
        return relatedMemories;
    }

    /** 웃음소리·배경음 표시만 있는 말은 빼고, 긴 말은 뒤쪽만 남긴다 */
    private static List<ChatMessage> toChatMessages(List<HistoryMessageResult> keptMessages) {
        List<ChatMessage> messages = new ArrayList<>();
        for (HistoryMessageResult keptMessage : keptMessages) {
            if (SoundAnnotation.isOnly(keptMessage.getContent())) {
                continue;
            }
            ChatMessage message = ChatMessage.of(keptMessage.getRole(), keptMessage.getContent());
            ChatMessage shortMessage = message.keepLast(MAX_MESSAGE_CHARS);
            messages.add(shortMessage);
        }
        return messages;
    }

    @PreDestroy
    void shutDown() {
        executor.shutdownNow();
    }
}
