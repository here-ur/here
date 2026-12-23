package ur.here.memory.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.common.crypto.FieldCipher;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.controller.port.LearnedPreferenceService;
import ur.here.memory.controller.port.MemoryService;
import ur.here.memory.domain.ChatContextState;
import ur.here.memory.domain.ConversationMemory;
import ur.here.memory.domain.dto.MemoryListResult;
import ur.here.memory.domain.dto.MemoryResult;
import ur.here.memory.domain.enums.SummaryTable;
import ur.here.memory.service.port.ConversationMemoryRepository;
import ur.here.memory.service.port.MemoryOrganizeRepository;

/**
 * 회원의 기억 조회와 삭제. 제한 시간(5초)은 Next와 같다.
 */
@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(MemoryProperties.class)
public class MemoryServiceImpl implements MemoryService {

    private static final int MAX_MEMORIES = 100;
    private static final int TIMEOUT_SECONDS = 5;
    /** 이보다 비슷해야 관련 있는 기억으로 본다(1이면 같은 뜻) */
    private static final double MIN_SIMILARITY = 0.30;
    private static final int MAX_RELATED_MEMORIES = 5;

    private final ConversationMemoryRepository conversationMemoryRepository;
    private final MemoryOrganizeRepository memoryOrganizeRepository;
    private final LearnedPreferenceService learnedPreferenceService;
    private final FieldCipher fieldCipher;
    private final MemoryProperties memoryProperties;
    private final Clock clock;

    /** 요약을 복호화해 돌려준다. 하나라도 복호화에 실패하면 전체가 실패한다 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public MemoryListResult findMemories(UUID userId) {
        if (!memoryProperties.isEnabled()) {
            return MemoryListResult.unavailable();
        }
        if (!fieldCipher.isConfigured()) {
            throw new BusinessException(ErrorCode.DATA_PROTECTION_UNAVAILABLE);
        }
        boolean consented = conversationMemoryRepository.existsMemoryConsent(userId);
        List<ConversationMemory> latestMemories = conversationMemoryRepository.findLatestMemories(userId, MAX_MEMORIES);

        List<MemoryResult> memories = decryptMemories(userId, latestMemories);
        return MemoryListResult.of(consented, memories);
    }

    /** 동의가 없으면 찾지 않는다 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public List<MemoryResult> findRelatedMemories(UUID userId, float[] embedding) {
        if (!conversationMemoryRepository.existsMemoryConsent(userId)) {
            return List.of();
        }
        List<ConversationMemory> similarMemories = conversationMemoryRepository.findSimilarMemories(
                userId, embedding, MIN_SIMILARITY, MAX_RELATED_MEMORIES);
        return decryptMemories(userId, similarMemories);
    }

    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public List<MemoryResult> findLatestReadyMemories(UUID userId, int limit) {
        List<ConversationMemory> readyMemories = conversationMemoryRepository.findLatestReadyMemories(userId, limit);
        return decryptMemories(userId, readyMemories);
    }

    /** 이 기억이 합쳐져 들어간 기억과, 그 대화에서 배운 선호도 함께 지운다. 대화 요약에도 그 내용이 남아 있을 수 있어 비우고, 진행 중이던 정리는 취소한다 */
    @Override
    @Transactional(timeout = TIMEOUT_SECONDS)
    public void forgetMemory(UUID userId, UUID memoryId) {
        conversationMemoryRepository.lockMember(userId);
        List<UUID> requestedIds = List.of(memoryId);
        List<ConversationMemory> myMemories = memoryOrganizeRepository.findMemories(userId, requestedIds);
        if (myMemories.isEmpty()) {
            throw new BusinessException(ErrorCode.MEMORY_NOT_FOUND);
        }

        Instant now = clock.instant();
        List<UUID> memoryIds = new ArrayList<>(requestedIds);
        List<UUID> mergedIntoIds = memoryOrganizeRepository.findMergedInto(memoryId);
        memoryIds.addAll(mergedIntoIds);
        memoryOrganizeRepository.markDeleted(userId, memoryIds, now);
        learnedPreferenceService.forgetLearnedWith(userId, memoryId);

        memoryOrganizeRepository.createStateIfMissing(userId);
        ChatContextState chatContextState = memoryOrganizeRepository.findStateWithLock(userId).orElseThrow();
        chatContextState.rewrite("", 0, now);
        memoryOrganizeRepository.deleteRuns(userId);
    }

    private List<MemoryResult> decryptMemories(UUID userId, List<ConversationMemory> memories) {
        MemoryCipher memoryCipher = MemoryCipher.of(fieldCipher, userId);
        List<MemoryResult> memoryResults = new ArrayList<>();
        for (ConversationMemory memory : memories) {
            String summary = memoryCipher.decryptSummary(
                    SummaryTable.CONVERSATION_MEMORIES, memory.getSummary(), memory.getSummaryKeyVersion());
            MemoryResult result = MemoryResult.of(
                    memory.getId(), memory.getStatus(), memory.getCreatedAt(), memory.getUpdatedAt(), summary);
            memoryResults.add(result);
        }
        return memoryResults;
    }
}
