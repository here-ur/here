package ur.here.memory.infrastructure;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.memory.domain.ConversationMemory;
import ur.here.memory.domain.dto.CandidateBatchResult;
import ur.here.memory.infrastructure.jpa.ConversationMemoryJpaRepository;
import ur.here.memory.service.port.ConversationMemoryRepository;

/**
 * 기억 저장소 구현.
 */
@Component
@RequiredArgsConstructor
class ConversationMemoryRepositoryImpl implements ConversationMemoryRepository {

    private final ConversationMemoryJpaRepository conversationMemoryJpaRepository;

    /** 요약 후보 */
    @Override
    public List<CandidateBatchResult> findCandidateBatches(int maxAttempts, Instant messagesKeptAfter, int limit) {
        List<Object[]> rows = conversationMemoryJpaRepository.findCandidateBatches(maxAttempts, messagesKeptAfter, limit);
        List<CandidateBatchResult> batches = new ArrayList<>();
        for (Object[] row : rows) {
            batches.add(CandidateBatchResult.of((UUID) row[0], (UUID) row[1]));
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

    /** 기억 키로 찾고 잠근다 */
    @Override
    public Optional<ConversationMemory> findWithLockBySourceKey(UUID userId, String sourceKey) {
        return conversationMemoryJpaRepository.findWithLockBySourceKey(userId, sourceKey);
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
    private static String vectorLiteral(float[] embedding) {
        StringBuilder literal = new StringBuilder("[");
        for (int i = 0; i < embedding.length; i++) {
            if (i > 0) {
                literal.append(',');
            }
            literal.append(embedding[i]);
        }
        return literal.append(']').toString();
    }
}
