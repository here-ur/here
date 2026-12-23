package ur.here.memory.infrastructure;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.memory.domain.ChatContextState;
import ur.here.memory.domain.ConversationMemory;
import ur.here.memory.domain.ConversationMessage;
import ur.here.memory.domain.MemoryOrganizeRun;
import ur.here.memory.infrastructure.jpa.ChatContextStateJpaRepository;
import ur.here.memory.infrastructure.jpa.ConversationMemoryJpaRepository;
import ur.here.memory.infrastructure.jpa.ConversationMessageJpaRepository;
import ur.here.memory.infrastructure.jpa.MemoryOrganizeRunJpaRepository;
import ur.here.memory.service.port.MemoryOrganizeRepository;

/**
 * 기억 정리 저장소 구현.
 */
@Component
@RequiredArgsConstructor
class MemoryOrganizeRepositoryImpl implements MemoryOrganizeRepository {

    private final MemoryOrganizeRunJpaRepository memoryOrganizeRunJpaRepository;
    private final ChatContextStateJpaRepository chatContextStateJpaRepository;
    private final ConversationMemoryJpaRepository conversationMemoryJpaRepository;
    private final ConversationMessageJpaRepository conversationMessageJpaRepository;

    /** 오래된 작업 기록 삭제 */
    @Override
    public int deleteRunsCreatedBefore(Instant cutoff) {
        return memoryOrganizeRunJpaRepository.deleteCreatedBefore(cutoff);
    }

    /** 정리할 거리가 있는 회원 */
    @Override
    public List<UUID> findMembersWithWork(Instant dayStart, Instant messagesKeptAfter) {
        return conversationMemoryJpaRepository.findMembersWithWork(dayStart, messagesKeptAfter);
    }

    /** 회원들의 최근 작업 기록 */
    @Override
    public List<MemoryOrganizeRun> findRunsSince(Collection<UUID> userIds, Instant since) {
        if (userIds.isEmpty()) {
            return List.of();
        }
        return memoryOrganizeRunJpaRepository.findSince(userIds, since);
    }

    /** 작업 기록을 찾고 잠근다 */
    @Override
    public Optional<MemoryOrganizeRun> findRunWithLock(UUID runId) {
        return memoryOrganizeRunJpaRepository.findWithLockById(runId);
    }

    /** 작업 기록 저장 */
    @Override
    public MemoryOrganizeRun saveRun(MemoryOrganizeRun run) {
        return memoryOrganizeRunJpaRepository.save(run);
    }

    /** 대화 요약 행이 없으면 만든다 */
    @Override
    public void createStateIfMissing(UUID userId) {
        chatContextStateJpaRepository.createIfMissing(userId);
    }

    /** 합쳐져 들어간 기억들 */
    @Override
    public List<UUID> findMergedInto(UUID memoryId) {
        return conversationMemoryJpaRepository.findMergedInto(memoryId);
    }

    /** 합치기로 이어진 기억들의 기억 키 */
    @Override
    public List<String> findMergedSourceKeys(UUID userId, UUID memoryId) {
        return conversationMemoryJpaRepository.findMergedSourceKeys(userId, memoryId);
    }

    /** 지운 기억의 기억 키 */
    @Override
    public List<String> findDeletedSourceKeys(UUID userId, Collection<String> sourceKeys) {
        if (sourceKeys.isEmpty()) {
            return List.of();
        }
        return conversationMemoryJpaRepository.findDeletedSourceKeys(userId, sourceKeys);
    }

    /** 회원의 정리 작업 기록 삭제 */
    @Override
    public void deleteRuns(UUID userId) {
        memoryOrganizeRunJpaRepository.deleteByUserId(userId);
    }

    /** 회원의 대화 요약과 정리 기록 삭제 */
    @Override
    public void deleteStateAndRuns(UUID userId) {
        chatContextStateJpaRepository.deleteSourcesByUserId(userId);
        chatContextStateJpaRepository.deleteStateByUserId(userId);
        memoryOrganizeRunJpaRepository.deleteByUserId(userId);
    }

    @Override
    public Optional<ChatContextState> findState(UUID userId) {
        return chatContextStateJpaRepository.findById(userId);
    }

    /** 대화 요약을 찾고 잠근다 */
    @Override
    public Optional<ChatContextState> findStateWithLock(UUID userId) {
        return chatContextStateJpaRepository.findWithLockByUserId(userId);
    }

    /** 오늘 안 본 기억과 가장 비슷한 기억 */
    @Override
    public List<ConversationMemory> findMemoriesToReview(UUID userId, Instant dayStart, int seedLimit, int neighborLimit) {
        return conversationMemoryJpaRepository.findMemoriesToReview(userId, dayStart, seedLimit, neighborLimit);
    }

    /** 대화 요약에 반영 안 된 묶음 */
    @Override
    public List<UUID> findUnreflectedBatches(UUID userId, Instant messagesKeptAfter, int limit) {
        return conversationMemoryJpaRepository.findUnreflectedBatches(userId, messagesKeptAfter, limit);
    }

    /** 묶음들의 원문 */
    @Override
    public List<ConversationMessage> findMessagesOfBatches(UUID userId, Collection<UUID> batchIds, Instant messagesKeptAfter) {
        if (batchIds.isEmpty()) {
            return List.of();
        }
        return conversationMessageJpaRepository.findByBatches(userId, batchIds, messagesKeptAfter);
    }

    /** 기억들 */
    @Override
    public List<ConversationMemory> findMemories(UUID userId, Collection<UUID> memoryIds) {
        if (memoryIds.isEmpty()) {
            return List.of();
        }
        return conversationMemoryJpaRepository.findByUserIdAndIdIn(userId, memoryIds);
    }

    /** 남아 있는 묶음 수 */
    @Override
    public int countBatches(UUID userId, Collection<UUID> batchIds) {
        if (batchIds.isEmpty()) {
            return 0;
        }
        return conversationMemoryJpaRepository.countBatches(userId, batchIds);
    }

    /** 합친 이력 */
    @Override
    public void addMergeSources(Collection<UUID> sourceIds, UUID targetId) {
        if (sourceIds.isEmpty()) {
            return;
        }
        UUID[] sourceIdArray = sourceIds.toArray(new UUID[0]);
        conversationMemoryJpaRepository.addMergeSources(sourceIdArray, targetId);
    }

    /** 합친 요약과 임베딩 쓰기 */
    @Override
    public void writeMergedSummary(UUID userId, UUID targetId, String summary, int summaryKeyVersion, float[] embedding,
            String summaryModel, String promptVersion, Instant now) {
        String vector = ConversationMemoryRepositoryImpl.vectorLiteral(embedding);
        conversationMemoryJpaRepository.writeMergedSummary(userId, targetId, summary, summaryKeyVersion, vector, summaryModel,
                promptVersion, now);
    }

    /** 삭제 상태로 */
    @Override
    public void markDeleted(UUID userId, Collection<UUID> memoryIds, Instant now) {
        if (memoryIds.isEmpty()) {
            return;
        }
        conversationMemoryJpaRepository.markDeleted(userId, memoryIds, now);
    }

    /** 정리에서 본 것으로 표시 */
    @Override
    public void markReviewed(UUID userId, Collection<UUID> memoryIds, boolean nightly, Instant now) {
        if (memoryIds.isEmpty()) {
            return;
        }
        conversationMemoryJpaRepository.markReviewed(userId, memoryIds, nightly, now);
    }

    /** 대화 요약에 반영한 묶음 */
    @Override
    public void addContextSources(UUID userId, Collection<UUID> batchIds) {
        if (batchIds.isEmpty()) {
            return;
        }
        UUID[] batches = batchIds.toArray(new UUID[0]);
        conversationMemoryJpaRepository.addContextSources(userId, batches);
    }
}
