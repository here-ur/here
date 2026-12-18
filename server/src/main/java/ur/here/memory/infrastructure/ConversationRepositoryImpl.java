package ur.here.memory.infrastructure;

import java.time.Instant;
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
}
