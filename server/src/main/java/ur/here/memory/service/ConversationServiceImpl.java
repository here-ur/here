package ur.here.memory.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.common.crypto.FieldCipher;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.controller.port.ConversationService;
import ur.here.memory.domain.ConversationMessage;
import ur.here.memory.domain.HistoryCursor;
import ur.here.memory.domain.dto.HistoryMessageResult;
import ur.here.memory.domain.dto.HistoryPageResult;
import ur.here.memory.service.port.ConversationMemoryRepository;
import ur.here.memory.service.port.ConversationRepository;

/**
 * 계정에 저장된 대화 읽기와 정리. 보관 기간은 ConversationMessage에 있다
 * (예전 DB 함수 list_conversation_messages, purge_expired_conversations와 같은 규칙).
 */
@Service
@RequiredArgsConstructor
public class ConversationServiceImpl implements ConversationService {

    private static final int PAGE_SIZE = 30;
    private static final int TIMEOUT_SECONDS = 8;

    private final ConversationRepository conversationRepository;
    private final ConversationMemoryRepository conversationMemoryRepository;
    private final FieldCipher fieldCipher;
    private final MemoryProperties memoryProperties;
    private final Clock clock;

    /** 확인 순서(기능 켜짐 → 동의 → 암호화 키 → 위치)는 Next와 같다 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public HistoryPageResult findHistory(UUID userId, String before, String id) {
        if (!memoryProperties.isEnabled()) {
            throw new BusinessException(ErrorCode.CONVERSATION_DISABLED);
        }
        if (!hasConversationConsent(userId)) {
            throw new BusinessException(ErrorCode.CONSENT_REQUIRED);
        }
        if (!fieldCipher.isConfigured()) {
            throw new BusinessException(ErrorCode.DATA_PROTECTION_UNAVAILABLE);
        }
        Optional<HistoryCursor> cursor = HistoryCursor.parse(before, id);

        // 다음 쪽이 있는지 알려고 하나 더 읽는다
        List<ConversationMessage> latestFirst = findLatestMessages(userId, cursor, PAGE_SIZE + 1);
        boolean hasMore = latestFirst.size() > PAGE_SIZE;
        if (!hasMore) {
            List<HistoryMessageResult> messages = decryptInSpokenOrder(userId, latestFirst);
            return HistoryPageResult.lastPage(messages);
        }
        List<ConversationMessage> page = latestFirst.subList(0, PAGE_SIZE);
        List<HistoryMessageResult> messages = decryptInSpokenOrder(userId, page);
        ConversationMessage oldest = page.getLast();
        HistoryCursor nextCursor = HistoryCursor.of(oldest.getCreatedAt(), oldest.getId());
        return HistoryPageResult.of(messages, nextCursor);
    }

    private boolean hasConversationConsent(UUID userId) {
        try {
            return conversationMemoryRepository.existsConversationConsent(userId);
        } catch (DataAccessException e) {
            throw new BusinessException(ErrorCode.CONVERSATION_SETTING_UNAVAILABLE, e);
        }
    }

    private List<ConversationMessage> findLatestMessages(UUID userId, Optional<HistoryCursor> cursor, int limit) {
        Instant now = clock.instant();
        Instant keptAfter = ConversationMessage.keptAfter(now);
        if (cursor.isEmpty()) {
            return conversationRepository.findLatestMessages(userId, keptAfter, limit);
        }
        return conversationRepository.findLatestMessagesBefore(userId, cursor.get(), keptAfter, limit);
    }

    /** 최근 것부터 읽은 원문을 풀어 말한 순서로 뒤집는다 */
    private List<HistoryMessageResult> decryptInSpokenOrder(UUID userId, List<ConversationMessage> latestFirst) {
        MemoryCipher memoryCipher = MemoryCipher.of(fieldCipher, userId);
        List<HistoryMessageResult> messages = new ArrayList<>();
        for (ConversationMessage message : latestFirst.reversed()) {
            String content = memoryCipher.decryptContent(message.getContent(), message.getContentKeyVersion());
            HistoryMessageResult result = HistoryMessageResult.of(
                    message.getId(), message.getRole(), content, message.getCreatedAt());
            messages.add(result);
        }
        return messages;
    }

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
