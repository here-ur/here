package ur.here.memory.service.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ur.here.memory.domain.ConversationMemory;
import ur.here.memory.domain.dto.CandidateBatchResult;

/**
 * 기억(conversation_memories) 저장소 포트.
 */
public interface ConversationMemoryRepository {

    /** 요약 후보(탈퇴 안 함, 동의 있음, 30일 안 대화 있음, 처음이거나 시도가 남음)와 기억 행 상태를 오래 기다린 순서로 전부 */
    List<CandidateBatchResult> findCandidateBatches(int maxAttempts, Instant messagesKeptAfter);

    /** 시도를 다 쓰고 처리 제한 시간도 지난 처리 중 행을 실패로 정리한다. 정리한 수를 돌려준다 */
    int failStuck(int maxAttempts, Instant leaseEndedAtOrBefore);

    /** 이 회원의 기억 작업을 트랜잭션이 끝날 때까지 한 곳만 하게 잠근다(기억 지우기 등과 겹치지 않게) */
    void lockMember(UUID userId);

    /** 탈퇴하지 않았고 대화 기억 동의(두 항목, 철회 안 함)가 있는지 */
    boolean existsConversationConsent(UUID userId);

    /** 탈퇴하지 않았고 기억 동의(두 항목, 철회 안 함)가 있는지. 대화 저장을 포함하지 않는 예전 동의 버전도 인정한다 */
    boolean existsMemoryConsent(UUID userId);

    /** 지금 받아야 하는 동의 버전 */
    Optional<String> findCurrentConsentVersion();

    /** 회원의 지우지 않은 기억을 최근에 만든 것부터 limit개 */
    List<ConversationMemory> findLatestMemories(UUID userId, int limit);

    /** 비슷한 정도가 minSimilarity보다 큰 완료된 기억을 가까운 것부터 limit개 */
    List<ConversationMemory> findSimilarMemories(UUID userId, float[] embedding, double minSimilarity, int limit);

    /** 회원의 완료된 기억을 최근에 만든 것부터 limit개 */
    List<ConversationMemory> findLatestReadyMemories(UUID userId, int limit);

    /** 회원의 기억 행을 기억 키로 찾고 잠근다 */
    Optional<ConversationMemory> findWithLockBySourceKey(UUID userId, String sourceKey);

    /** 회원의 지우지 않은 기억을 모두 삭제 상태로(요약·임베딩 비움) */
    void markAllDeleted(UUID userId, Instant now);

    /** 기억 행을 ID로 찾고 잠근다 */
    Optional<ConversationMemory> findWithLockById(UUID id);

    /** 새 기억 행을 넣거나 바뀐 값을 저장한다 */
    ConversationMemory save(ConversationMemory memory);

    /** 요약(암호화됨)과 임베딩을 한 번에 저장하고 완료(ready)로 바꾼다 */
    void complete(UUID id, String summary, int summaryKeyVersion, float[] embedding, String summaryModel, String promptVersion,
            Instant now);
}
