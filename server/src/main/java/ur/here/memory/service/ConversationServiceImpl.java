package ur.here.memory.service;

import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.memory.controller.port.ConversationService;
import ur.here.memory.domain.ConversationMessage;
import ur.here.memory.service.port.ConversationRepository;

/**
 * 대화 원문 정리. 보관 기간은 ConversationMessage에 있다(예전 DB 함수 purge_expired_conversations와 같은 규칙).
 */
@Service
@RequiredArgsConstructor
public class ConversationServiceImpl implements ConversationService {

    private final ConversationRepository conversationRepository;
    private final Clock clock;

    /** 보관 기간이 끝난 원문을 지우고, 원문이 남지 않은 묶음도 지운다 */
    @Override
    @Transactional
    public int deleteExpiredMessages() {
        Instant now = clock.instant();
        Instant cutoff = ConversationMessage.expiredAtOrBefore(now);
        int deleted = conversationRepository.deleteMessagesCreatedAtOrBefore(cutoff);
        conversationRepository.deleteEmptyBatches();
        return deleted;
    }
}
