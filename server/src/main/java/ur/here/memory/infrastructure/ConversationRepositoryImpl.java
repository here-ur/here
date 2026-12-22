package ur.here.memory.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ur.here.memory.domain.ConversationMessage;
import ur.here.memory.domain.HistoryCursor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.memory.infrastructure.jpa.ConversationMessageJpaRepository;
import ur.here.memory.service.port.ConversationRepository;

/**
 * 대화 원문 저장소 구현.
 */
@Component
@RequiredArgsConstructor
class ConversationRepositoryImpl implements ConversationRepository {

    private final ConversationMessageJpaRepository conversationMessageJpaRepository;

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
}
