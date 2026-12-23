package ur.here.memory.service.port;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ur.here.memory.domain.ChatContextState;
import ur.here.memory.domain.ConversationMemory;
import ur.here.memory.domain.ConversationMessage;
import ur.here.memory.domain.MemoryOrganizeRun;

/**
 * 기억 정리(새벽 정리) 저장소 포트. 예전 DB 함수 issue/claim/finish_context_work의 쿼리를 옮긴 것이다.
 */
public interface MemoryOrganizeRepository {

    /** 보관 기간이 끝난 작업 기록을 지운다. 지운 수를 돌려준다 */
    int deleteRunsCreatedBefore(Instant cutoff);

    /** 정리할 거리가 있는 회원(탈퇴 안 함, 동의 있음, 오늘 안 본 기억이나 대화 요약에 반영 안 된 대화가 있음)을 회원 ID 순으로 */
    List<UUID> findMembersWithWork(Instant dayStart, Instant messagesKeptAfter);

    /** 회원들의 since 이후 작업 기록 */
    List<MemoryOrganizeRun> findRunsSince(Collection<UUID> userIds, Instant since);

    /** 작업 기록을 찾고 잠근다 */
    Optional<MemoryOrganizeRun> findRunWithLock(UUID runId);

    /** 새 작업 기록을 넣거나 바뀐 값을 저장한다 */
    MemoryOrganizeRun saveRun(MemoryOrganizeRun run);

    /** 회원의 대화 요약 행이 없으면 빈 행을 만든다 */
    void createStateIfMissing(UUID userId);

    /** 이 기억이 합쳐져 들어간 기억들(여러 번 합쳤으면 끝까지 따라간다) */
    List<UUID> findMergedInto(UUID memoryId);

    /** 이 기억과, 합치기로 이어진 기억들의 기억 키(합쳐져 들어간 기억, 그 기억에 합쳐진 다른 기억까지) */
    List<String> findMergedSourceKeys(UUID userId, UUID memoryId);

    /** 기억 키들 중 지운 기억의 것 */
    List<String> findDeletedSourceKeys(UUID userId, Collection<String> sourceKeys);

    /** 회원의 정리 작업 기록을 모두 지운다(진행 중이던 정리는 결과를 저장하지 못한다) */
    void deleteRuns(UUID userId);

    /** 회원의 대화 요약, 반영한 묶음 기록, 정리 작업 기록을 모두 지운다 */
    void deleteStateAndRuns(UUID userId);

    /** 회원의 대화 요약 */
    Optional<ChatContextState> findState(UUID userId);

    /** 회원의 대화 요약을 찾고 잠근다 */
    Optional<ChatContextState> findStateWithLock(UUID userId);

    /** 오늘 안 본 기억(최대 seedLimit개)과 각각 가장 비슷한 기억(최대 neighborLimit개씩)을 만든 순서로 */
    List<ConversationMemory> findMemoriesToReview(UUID userId, Instant dayStart, int seedLimit, int neighborLimit);

    /** 대화 요약에 아직 반영 안 된 대화 묶음(30일 안 원문 있음, 지운 기억의 묶음 아님)을 오래된 순서로 limit개 */
    List<UUID> findUnreflectedBatches(UUID userId, Instant messagesKeptAfter, int limit);

    /** 묶음들의 원문(30일 안)을 말한 순서로 */
    List<ConversationMessage> findMessagesOfBatches(UUID userId, Collection<UUID> batchIds, Instant messagesKeptAfter);

    /** 기억들을 찾는다(저장 직전 비교용) */
    List<ConversationMemory> findMemories(UUID userId, Collection<UUID> memoryIds);

    /** 묶음 중 아직 남아 있는 수 */
    int countBatches(UUID userId, Collection<UUID> batchIds);

    /** 합쳐진 기억이 어느 기억으로 갔는지 남긴다 */
    void addMergeSources(Collection<UUID> sourceIds, UUID targetId);

    /** 남길 기억에 합친 요약(암호화됨)과 임베딩을 쓴다 */
    void writeMergedSummary(UUID userId, UUID targetId, String summary, int summaryKeyVersion, float[] embedding,
            String summaryModel, String promptVersion, Instant now);

    /** 기억들을 삭제 상태로(요약·임베딩 비움) */
    void markDeleted(UUID userId, Collection<UUID> memoryIds, Instant now);

    /** 기억들을 정리에서 본 것으로 표시한다(새벽 정리면 새벽 정리 시각도) */
    void markReviewed(UUID userId, Collection<UUID> memoryIds, boolean nightly, Instant now);

    /** 대화 요약에 반영한 묶음을 남긴다 */
    void addContextSources(UUID userId, Collection<UUID> batchIds);
}
