package ur.here.memory.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.common.crypto.FieldCipher;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.controller.port.ConversationService;
import ur.here.memory.controller.port.LearnedPreferenceService;
import ur.here.memory.controller.port.MemoryConsentGate;
import ur.here.memory.domain.ConversationBatch;
import ur.here.memory.domain.ConversationMessage;
import ur.here.memory.domain.HistoryCursor;
import ur.here.memory.domain.dto.BatchMessage;
import ur.here.memory.domain.dto.ConversationBatchRequest;
import ur.here.memory.domain.dto.EncryptedContent;
import ur.here.memory.domain.dto.HistoryMessageResult;
import ur.here.memory.domain.dto.HistoryPageResult;
import ur.here.memory.domain.dto.KeptMessageStats;
import ur.here.memory.domain.dto.MessageRequest;
import ur.here.memory.service.port.ConversationMemoryRepository;
import ur.here.memory.service.port.ConversationRepository;

/**
 * 계정에 저장된 대화 저장·읽기와 정리. 보관 기간은 ConversationMessage에 있다
 * (예전 DB 함수 save_conversation_batch, list_conversation_messages, purge_expired_conversations와 같은 규칙).
 */
@Service
@RequiredArgsConstructor
public class ConversationServiceImpl implements ConversationService {

    private static final int PAGE_SIZE = 30;
    private static final int TIMEOUT_SECONDS = 8;
    /** Next가 지문을 만들 때 쓴 시각 형식(toISOString). 같아야 이관 전에 저장한 묶음을 알아본다 */
    private static final DateTimeFormatter JS_ISO_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

    private final ConversationRepository conversationRepository;
    private final ConversationMemoryRepository conversationMemoryRepository;
    private final FieldCipher fieldCipher;
    private final MemoryConsentGate memoryConsentGate;
    private final LearnedPreferenceService learnedPreferenceService;
    private final Clock clock;

    /** 확인 순서(기능 켜짐 → 동의 → 암호화 키)는 Next와 같다 */
    @Override
    public void requireAccess(UUID userId) {
        if (!memoryConsentGate.isMemoryEnabled()) {
            throw new BusinessException(ErrorCode.CONVERSATION_DISABLED);
        }
        if (!memoryConsentGate.hasConversationConsent(userId)) {
            throw new BusinessException(ErrorCode.CONSENT_REQUIRED);
        }
        requireCipher();
    }

    private void requireCipher() {
        if (!fieldCipher.isConfigured()) {
            throw new BusinessException(ErrorCode.DATA_PROTECTION_UNAVAILABLE);
        }
    }

    /** 회원 단위 잠금을 잡고 저장한다. 그사이 동의를 철회했으면 저장하지 않는다. 이미 저장한 묶음이 다시 와도 선호는 확인한다 */
    @Override
    @Transactional(timeout = TIMEOUT_SECONDS)
    public void saveBatch(UUID userId, ConversationBatchRequest batchRequest) {
        conversationMemoryRepository.lockMember(userId);
        if (!memoryConsentGate.hasConversationConsent(userId)) {
            throw new BusinessException(ErrorCode.CONVERSATION_SAVE_FAILED);
        }
        MemoryCipher memoryCipher = MemoryCipher.of(fieldCipher, userId);
        // 같은 묶음을 다시 보내면 내용이 같을 때만 성공으로 본다(멱등)
        String fingerprint = fingerprintOf(memoryCipher, batchRequest);
        Optional<ConversationBatch> savedBatch = conversationRepository.findBatch(userId, batchRequest.getId());
        if (savedBatch.isPresent()) {
            requireSame(savedBatch.get().isSameAs(fingerprint));
        } else {
            saveNewBatch(userId, batchRequest, memoryCipher, fingerprint);
        }
        // 같은 트랜잭션에서 선호를 배운다(원문과 선호가 함께 저장되거나 함께 실패)
        learnedPreferenceService.learnFrom(userId, batchRequest.getMessages());
    }

    private void saveNewBatch(UUID userId, ConversationBatchRequest batchRequest, MemoryCipher memoryCipher,
            String fingerprint) {
        Instant now = clock.instant();
        ConversationBatch conversationBatch = ConversationBatch.create(userId, batchRequest.getId(), fingerprint, now);
        List<ConversationMessage> newMessages = findNewMessages(conversationBatch, batchRequest, memoryCipher, now);
        conversationRepository.saveBatch(conversationBatch);
        conversationRepository.saveMessages(newMessages);
    }

    private static String fingerprintOf(MemoryCipher memoryCipher, ConversationBatchRequest batchRequest) {
        List<BatchMessage> batchMessages = new ArrayList<>();
        for (MessageRequest message : batchRequest.getMessages()) {
            String id = message.getId().toString();
            String role = message.getRole().name().toLowerCase();
            String spokenAt = JS_ISO_TIME.format(message.getSpokenAt());
            BatchMessage batchMessage = BatchMessage.of(id, role, spokenAt, message.getContent());
            batchMessages.add(batchMessage);
        }
        return memoryCipher.batchFingerprint(batchMessages);
    }

    /** 아직 저장하지 않은 원문만 암호화한다. 이미 저장된 원문은 덮어쓰지 않는다 */
    private List<ConversationMessage> findNewMessages(ConversationBatch conversationBatch,
            ConversationBatchRequest batchRequest, MemoryCipher memoryCipher, Instant now) {
        Map<UUID, ConversationMessage> savedMessages = findSavedMessages(conversationBatch.getUserId(), batchRequest);
        List<ConversationMessage> newMessages = new ArrayList<>();
        for (MessageRequest message : batchRequest.getMessages()) {
            EncryptedContent encryptedContent = memoryCipher.encryptContent(message.getContent());
            ConversationMessage savedMessage = savedMessages.get(message.getId());
            if (savedMessage != null) {
                requireSame(savedMessage.isSameAs(message.getRole(), message.getSpokenAt(), encryptedContent.getHash()));
                continue;
            }
            ConversationMessage newMessage = ConversationMessage.create(conversationBatch, message.getId(),
                    message.getRole(), message.getSpokenAt(), encryptedContent, now);
            newMessages.add(newMessage);
        }
        return newMessages;
    }

    private Map<UUID, ConversationMessage> findSavedMessages(UUID userId, ConversationBatchRequest batchRequest) {
        List<UUID> messageIds = batchRequest.getMessages().stream()
                .map(MessageRequest::getId)
                .toList();
        Map<UUID, ConversationMessage> savedMessages = new HashMap<>();
        for (ConversationMessage savedMessage : conversationRepository.findMessagesByIds(userId, messageIds)) {
            savedMessages.put(savedMessage.getMessageId(), savedMessage);
        }
        return savedMessages;
    }

    /** 같은 ID로 다른 내용이 오면 저장하지 않는다 */
    private static void requireSame(boolean same) {
        if (!same) {
            throw new BusinessException(ErrorCode.CONVERSATION_SAVE_FAILED);
        }
    }

    /** 최근 원문을 복호화해 말한 순서로 돌려준다. 회원이 지운 기억의 원문은 뺀다 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public List<HistoryMessageResult> findRecentMessages(UUID userId, int limit) {
        requireCipher();
        Instant keptAfter = ConversationMessage.keptAfter(clock.instant());
        List<ConversationMessage> latestFirst =
                conversationRepository.findLatestRememberedMessages(userId, keptAfter, limit);
        return decryptInSpokenOrder(userId, latestFirst);
    }

    /** 보관 중인 원문을 모두 복호화해 돌려준다 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public List<HistoryMessageResult> findKeptMessages(UUID userId) {
        requireCipher();
        Instant keptAfter = ConversationMessage.keptAfter(clock.instant());
        List<ConversationMessage> keptMessages = conversationRepository.findKeptMessages(userId, keptAfter);
        return decrypt(userId, keptMessages);
    }

    /** 보관 중인 원문의 개수와 마지막으로 받은 시각 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public KeptMessageStats findKeptMessageStats(UUID userId) {
        Instant keptAfter = ConversationMessage.keptAfter(clock.instant());
        return conversationRepository.findKeptMessageStats(userId, keptAfter);
    }

    /** 확인 순서(기능 켜짐 → 동의 → 암호화 키 → 위치)는 Next와 같다 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public HistoryPageResult findHistory(UUID userId, String before, String id) {
        requireAccess(userId);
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
        HistoryCursor nextCursor = HistoryCursor.of(oldest.getCreatedAt(), oldest.getMessageId());
        return HistoryPageResult.of(messages, nextCursor);
    }

    private List<ConversationMessage> findLatestMessages(UUID userId, Optional<HistoryCursor> cursor, int limit) {
        Instant now = clock.instant();
        Instant keptAfter = ConversationMessage.keptAfter(now);
        if (cursor.isEmpty()) {
            return conversationRepository.findLatestMessages(userId, keptAfter, limit);
        }
        return conversationRepository.findLatestMessagesBefore(userId, cursor.get(), keptAfter, limit);
    }

    /** 최근 것부터 읽은 원문을 복호화해 말한 순서로 뒤집는다 */
    private List<HistoryMessageResult> decryptInSpokenOrder(UUID userId, List<ConversationMessage> latestFirst) {
        List<ConversationMessage> spokenOrder = latestFirst.reversed();
        return decrypt(userId, spokenOrder);
    }

    private List<HistoryMessageResult> decrypt(UUID userId, List<ConversationMessage> encryptedMessages) {
        MemoryCipher memoryCipher = MemoryCipher.of(fieldCipher, userId);
        List<HistoryMessageResult> messages = new ArrayList<>();
        for (ConversationMessage message : encryptedMessages) {
            String content = memoryCipher.decryptContent(message.getContent(), message.getContentKeyVersion());
            HistoryMessageResult result = HistoryMessageResult.of(
                    message.getMessageId(), message.getRole(), content, message.getCreatedAt());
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
