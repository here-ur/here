package ur.here.memory.infrastructure;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import ur.here.memory.domain.ConversationMemory;
import ur.here.memory.domain.dto.CandidateBatchResult;
import ur.here.memory.domain.enums.MemoryStatus;
import ur.here.memory.infrastructure.jpa.ConversationMemoryJpaRepository;
import ur.here.memory.service.port.ConversationMemoryRepository;

/**
 * 기억 저장소 구현.
 */
@Component
@RequiredArgsConstructor
class ConversationMemoryRepositoryImpl implements ConversationMemoryRepository {

    private final ConversationMemoryJpaRepository conversationMemoryJpaRepository;

    /** 요약 후보와 기억 행 상태 */
    @Override
    public List<CandidateBatchResult> findCandidateBatches(int maxAttempts, Instant messagesKeptAfter) {
        List<Object[]> rows = conversationMemoryJpaRepository.findCandidateBatches(maxAttempts, messagesKeptAfter);
        List<CandidateBatchResult> batches = new ArrayList<>();
        for (Object[] row : rows) {
            batches.add(toCandidate(row));
        }
        return batches;
    }

    /** 멈춘 마지막 시도를 실패로 정리 */
    @Override
    public int failStuck(int maxAttempts, Instant leaseEndedAtOrBefore) {
        return conversationMemoryJpaRepository.failStuck(maxAttempts, leaseEndedAtOrBefore);
    }

    /** 회원 단위 잠금 */
    @Override
    public void lockMember(UUID userId) {
        conversationMemoryJpaRepository.lockMember(userId);
    }

    /** 대화 기억 동의가 있고 탈퇴하지 않았는지 */
    @Override
    public boolean existsConversationConsent(UUID userId) {
        return conversationMemoryJpaRepository.existsConversationConsent(userId);
    }

    /** 기억 동의가 있고 탈퇴하지 않았는지 */
    @Override
    public boolean existsMemoryConsent(UUID userId) {
        return conversationMemoryJpaRepository.existsMemoryConsent(userId);
    }

    /** 지금 받아야 하는 동의 버전 */
    @Override
    public Optional<String> findCurrentConsentVersion() {
        return conversationMemoryJpaRepository.findCurrentConsentVersion();
    }

    /** 지우지 않은 최근 기억 */
    @Override
    public List<ConversationMemory> findLatestMemories(UUID userId, int limit) {
        return conversationMemoryJpaRepository.findLatestMemories(userId, limit);
    }

    /** 같은 임베딩 모델로 만든 기억끼리만 비교한다 */
    @Override
    public List<ConversationMemory> findSimilarMemories(UUID userId, float[] embedding, double minSimilarity, int limit) {
        String vector = vectorLiteral(embedding);
        return conversationMemoryJpaRepository.findSimilar(userId, vector, ConversationMemory.EMBEDDING_MODEL, minSimilarity, limit);
    }

    /** 완료된 기억을 최근 것부터 */
    @Override
    public List<ConversationMemory> findLatestReadyMemories(UUID userId, int limit) {
        return conversationMemoryJpaRepository.findByUserIdAndStatusOrderByCreatedAtDesc(userId, MemoryStatus.READY, Limit.of(limit));
    }

    /** 기억 키로 찾고 잠근다 */
    @Override
    public Optional<ConversationMemory> findWithLockBySourceKey(UUID userId, String sourceKey) {
        return conversationMemoryJpaRepository.findWithLockBySourceKey(userId, sourceKey);
    }

    /** 회원의 기억 모두 삭제 상태로 */
    @Override
    public void markAllDeleted(UUID userId, Instant now) {
        conversationMemoryJpaRepository.markAllDeleted(userId, now);
    }

    /** ID로 찾고 잠근다 */
    @Override
    public Optional<ConversationMemory> findWithLockById(UUID id) {
        return conversationMemoryJpaRepository.findWithLockById(id);
    }

    /** 저장 */
    @Override
    public ConversationMemory save(ConversationMemory memory) {
        return conversationMemoryJpaRepository.save(memory);
    }

    /** 요약과 임베딩을 함께 저장하고 완료로 바꾼다 */
    @Override
    public void complete(UUID id, String summary, int summaryKeyVersion, float[] embedding, String summaryModel, String promptVersion,
            Instant now) {
        String vector = vectorLiteral(embedding);
        conversationMemoryJpaRepository.complete(id, summary, summaryKeyVersion, vector, summaryModel, promptVersion, now);
    }

    /** pgvector 입력 형식 "[0.1,0.2,...]" */
    static String vectorLiteral(float[] embedding) {
        StringBuilder literal = new StringBuilder("[");
        for (int i = 0; i < embedding.length; i++) {
            if (i > 0) {
                literal.append(',');
            }
            literal.append(embedding[i]);
        }
        return literal.append(']').toString();
    }

    /** 행 → 후보. 기억 행이 없으면(처음) 상태 열이 비어 있다 */
    private static CandidateBatchResult toCandidate(Object[] row) {
        UUID userId = (UUID) row[0];
        UUID batchId = (UUID) row[1];
        if (row[2] == null) {
            return CandidateBatchResult.firstTime(userId, batchId);
        }
        String statusValue = ((String) row[2]).toUpperCase();
        MemoryStatus status = MemoryStatus.valueOf(statusValue);
        int attempts = ((Number) row[3]).intValue();
        Instant lastTriedAt = toInstant(row[4]);
        return CandidateBatchResult.tried(userId, batchId, status, attempts, lastTriedAt);
    }

    /** 드라이버가 돌려주는 시각 형식을 Instant로 */
    private static Instant toInstant(Object value) {
        if (value instanceof Instant instant) {
            return instant;
        }
        if (value instanceof OffsetDateTime offsetDateTime) {
            return offsetDateTime.toInstant();
        }
        return ((Timestamp) value).toInstant();
    }
}
