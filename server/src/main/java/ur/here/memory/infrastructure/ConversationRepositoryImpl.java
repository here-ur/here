package ur.here.memory.infrastructure;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ur.here.memory.domain.ConversationBatch;
import ur.here.memory.domain.ConversationMessage;
import ur.here.memory.domain.HistoryCursor;
import ur.here.memory.domain.dto.KeptMessageStats;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.memory.infrastructure.jpa.ConversationBatchJpaRepository;
import ur.here.memory.infrastructure.jpa.ConversationMessageJpaRepository;
import ur.here.memory.service.port.ConversationRepository;

/**
 * 대화 원문 저장소 구현.
 */
@Component
@RequiredArgsConstructor
class ConversationRepositoryImpl implements ConversationRepository {

    private final ConversationMessageJpaRepository conversationMessageJpaRepository;
    private final ConversationBatchJpaRepository conversationBatchJpaRepository;

    /** cutoff 이전(포함)에 만든 대화 원문을 지운다 */
    @Override
    public int deleteMessagesCreatedAtOrBefore(Instant cutoff) {
        return conversationMessageJpaRepository.deleteCreatedAtOrBefore(cutoff);
    }

    /** 원문이 남지 않은 대화 묶음을 지운다 */
    @Override
    public int deleteEmptyBatches() {
        return conversationMessageJpaRepository.deleteEmptyBatches();
    }

    /** 회원의 대화 전체 삭제 */
    @Override
    public void deleteBatches(UUID userId) {
        conversationMessageJpaRepository.deleteBatches(userId);
    }

    /** 회원의 최근 원문(지운 기억에 든 것은 제외) */
    @Override
    public List<ConversationMessage> findLatestRememberedMessages(UUID userId, Instant keptAfter, int limit) {
        return conversationMessageJpaRepository.findLatestRememberedMessages(userId, keptAfter, limit);
    }

    /** 회원의 최근 원문 */
    @Override
    public List<ConversationMessage> findLatestMessages(UUID userId, Instant keptAfter, int limit) {
        return conversationMessageJpaRepository.findLatestMessages(userId, keptAfter, limit);
    }

    /** 회원의 cursor보다 앞선 원문 */
    @Override
    public List<ConversationMessage> findLatestMessagesBefore(UUID userId, HistoryCursor cursor, Instant keptAfter, int limit) {
        return conversationMessageJpaRepository.findLatestMessagesBeforeCursor(
                userId, cursor.getCreatedAt(), cursor.getMessageId(), keptAfter, limit);
    }

    /** 묶음의 원문(보관 기간 안) */
    @Override
    public List<ConversationMessage> findBatchMessages(UUID userId, UUID batchId, Instant keptAfter) {
        return conversationMessageJpaRepository.findBatchMessages(userId, batchId, keptAfter);
    }

    /** 묶음 바로 앞 원문. 최근 것부터 읽어 오므로 말한 순서로 뒤집는다 */
    @Override
    public List<ConversationMessage> findMessagesBefore(UUID userId, UUID batchId, Instant keptAfter, int limit) {
        List<ConversationMessage> latestFirst = conversationMessageJpaRepository.findLatestMessagesBefore(userId, batchId, keptAfter, limit);
        return latestFirst.reversed();
    }

    /** 회원의 보관 중인 원문 전부 */
    @Override
    public List<ConversationMessage> findKeptMessages(UUID userId, Instant keptAfter) {
        return conversationMessageJpaRepository.findKeptMessages(userId, keptAfter);
    }

    /** 보관 중인 원문의 개수와 마지막으로 받은 시각. 집계 쿼리라 결과는 늘 한 줄이다 */
    @Override
    public KeptMessageStats findKeptMessageStats(UUID userId, Instant keptAfter) {
        List<Object[]> rows = conversationMessageJpaRepository.findKeptMessageStats(userId, keptAfter);
        Object[] row = rows.getFirst();
        long count = (Long) row[0];
        Instant lastReceivedAt = (Instant) row[1];
        return KeptMessageStats.of(count, lastReceivedAt);
    }

    /** 회원의 원문 중 이 ID들인 것 */
    @Override
    public List<ConversationMessage> findMessagesByIds(UUID userId, Collection<UUID> messageIds) {
        return conversationMessageJpaRepository.findByIds(userId, messageIds);
    }

    /** 회원의 대화 묶음 */
    @Override
    public Optional<ConversationBatch> findBatch(UUID userId, UUID batchId) {
        return conversationBatchJpaRepository.findByUserIdAndId(userId, batchId);
    }

    @Override
    public void saveBatch(ConversationBatch batch) {
        conversationBatchJpaRepository.save(batch);
    }

    @Override
    public void saveMessages(List<ConversationMessage> messages) {
        conversationMessageJpaRepository.saveAll(messages);
    }
}
