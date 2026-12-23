package ur.here.memory.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.common.crypto.EncryptedField;
import ur.here.common.crypto.FieldCipher;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.controller.port.LearnedPreferenceService;
import ur.here.memory.domain.ChatContextState;
import ur.here.memory.domain.ConversationMemory;
import ur.here.memory.domain.ConversationMessage;
import ur.here.memory.domain.ConversationPreference;
import ur.here.memory.domain.LearnedPreferences;
import ur.here.memory.domain.MemberPreferences;
import ur.here.memory.domain.MessagePosition;
import ur.here.memory.domain.PreferenceChangeParser;
import ur.here.memory.domain.PrivacyConsent;
import ur.here.memory.domain.dto.MessageRequest;
import ur.here.memory.domain.dto.PendingTurnRequest;
import ur.here.memory.domain.dto.PreferenceChange;
import ur.here.memory.domain.dto.PreferenceEvidence;
import ur.here.memory.domain.enums.MessageRole;
import ur.here.memory.domain.enums.PreferenceKey;
import ur.here.memory.domain.enums.PreferenceValue;
import ur.here.memory.service.port.ConversationMemoryRepository;
import ur.here.memory.service.port.ConversationPreferenceRepository;
import ur.here.memory.service.port.ConversationRepository;
import ur.here.memory.service.port.MemoryOrganizeRepository;
import ur.here.memory.service.port.PrivacyConsentRepository;

/**
 * 대화에서 배운 선호의 저장과 조회(예전 DB 함수 save_conversation_with_preferences, read_conversation_preferences와 같은 규칙).
 */
@Service
@RequiredArgsConstructor
public class LearnedPreferenceServiceImpl implements LearnedPreferenceService {

    private static final int TIMEOUT_SECONDS = 5;
    /** 기기 시계가 조금 빠른 것은 봐준다 */
    private static final Duration CLOCK_SKEW = Duration.ofMinutes(5);

    private final ConversationPreferenceRepository conversationPreferenceRepository;
    private final ConversationRepository conversationRepository;
    private final ConversationMemoryRepository conversationMemoryRepository;
    private final MemoryOrganizeRepository memoryOrganizeRepository;
    private final PrivacyConsentRepository privacyConsentRepository;
    private final FieldCipher fieldCipher;
    private final Clock clock;

    /** 선호를 말하지 않은 대화가 대부분이라, 그때는 쿼리 없이 끝난다 */
    @Override
    @Transactional(timeout = TIMEOUT_SECONDS)
    public void learnFrom(UUID userId, List<MessageRequest> messages) {
        // 선호를 뽑을 말이 없으면 DB를 읽지 않는다
        Map<UUID, List<PreferenceEvidence>> evidencesByMessage = findEvidences(messages);
        if (evidencesByMessage.isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        MemoryCipher memoryCipher = MemoryCipher.of(fieldCipher, userId);
        // 저장된 원문과 내용 해시가 같은 말만 근거로 쓴다
        Set<UUID> evidenceIds = evidencesByMessage.keySet();
        List<ConversationMessage> sourceMessages = findSourceMessages(userId, messages, evidenceIds, memoryCipher, now);
        if (sourceMessages.isEmpty()) {
            return;
        }

        List<ConversationPreference> savedPreferences = conversationPreferenceRepository.findPreferences(userId);
        MemberPreferences memberPreferences = MemberPreferences.of(savedPreferences);
        // 말한 순서대로 적용한다(나중 말이 앞의 선호를 바꾸거나 지움)
        boolean changed = false;
        for (ConversationMessage sourceMessage : sourceMessages) {
            for (PreferenceEvidence evidence : evidencesByMessage.get(sourceMessage.getMessageId())) {
                EncryptedField encryptedPreference = encrypt(memoryCipher, sourceMessage, evidence);
                boolean learned = memberPreferences.learn(sourceMessage, evidence, encryptedPreference);
                changed = changed || learned;
            }
        }
        if (changed) {
            conversationPreferenceRepository.deletePreferences(memberPreferences.getRemovedPreferences());
            conversationPreferenceRepository.savePreferences(memberPreferences.getPreferences());
            // 바뀐 선호가 다음 대화 맥락에 반영되게 버전을 올린다
            raiseContextRevision(userId, now);
        }
    }

    /** 선호를 말한 원문만 말한 차례대로 */
    private static Map<UUID, List<PreferenceEvidence>> findEvidences(List<MessageRequest> messages) {
        Map<UUID, List<PreferenceEvidence>> evidencesByMessage = new LinkedHashMap<>();
        for (MessageRequest message : messages) {
            if (message.getRole() != MessageRole.USER) {
                continue;
            }
            List<PreferenceEvidence> evidences = PreferenceEvidence.findAll(message.getContent());
            if (!evidences.isEmpty()) {
                evidencesByMessage.put(message.getId(), evidences);
            }
        }
        return evidencesByMessage;
    }

    /** 근거로 쓸 수 있는 저장된 원문. 시각과 묶음은 받은 값이 아니라 저장된 값을 쓴다 */
    private List<ConversationMessage> findSourceMessages(UUID userId, List<MessageRequest> messages,
            Set<UUID> evidenceIds, MemoryCipher memoryCipher, Instant now) {
        Map<UUID, ConversationMessage> savedMessages = new HashMap<>();
        for (ConversationMessage savedMessage : conversationRepository.findMessagesByIds(userId, evidenceIds)) {
            savedMessages.put(savedMessage.getMessageId(), savedMessage);
        }
        Set<String> deletedSourceKeys = findDeletedSourceKeys(userId, savedMessages);
        Optional<Instant> acceptedAgainAt = findAcceptedAgainAt(userId);

        List<ConversationMessage> sourceMessages = new ArrayList<>();
        for (MessageRequest message : messages) {
            ConversationMessage savedMessage = savedMessages.get(message.getId());
            if (savedMessage == null || !isSameContent(savedMessage, message, memoryCipher)) {
                continue;
            }
            String sourceKey = ConversationMemory.sourceKeyOfBatch(savedMessage.getBatchId());
            boolean forgotten = deletedSourceKeys.contains(sourceKey);
            if (!forgotten && isUsableTime(savedMessage.getCreatedAt(), acceptedAgainAt, now)) {
                sourceMessages.add(savedMessage);
            }
        }
        return sourceMessages;
    }

    /** 암호화 전 예전 원문에는 해시가 없어 같은 말인지 확인할 수 없다. 이런 원문에서는 배우지 않는다 */
    private static boolean isSameContent(ConversationMessage savedMessage, MessageRequest message,
            MemoryCipher memoryCipher) {
        String contentHash = memoryCipher.contentHash(message.getContent());
        return savedMessage.getRole() == MessageRole.USER && contentHash.equals(savedMessage.getContentHash());
    }

    private Set<String> findDeletedSourceKeys(UUID userId, Map<UUID, ConversationMessage> savedMessages) {
        Set<String> sourceKeys = new HashSet<>();
        for (ConversationMessage savedMessage : savedMessages.values()) {
            String sourceKey = ConversationMemory.sourceKeyOfBatch(savedMessage.getBatchId());
            sourceKeys.add(sourceKey);
        }
        List<String> deletedSourceKeys = memoryOrganizeRepository.findDeletedSourceKeys(userId, sourceKeys);
        return new HashSet<>(deletedSourceKeys);
    }

    /** 동의를 철회했다가 다시 동의한 시각. 철회한 적이 없으면 비어 있다 */
    private Optional<Instant> findAcceptedAgainAt(UUID userId) {
        if (!privacyConsentRepository.existsRevokedEvent(userId)) {
            return Optional.empty();
        }
        return privacyConsentRepository.findByUserId(userId).map(PrivacyConsent::getAcceptedAt);
    }

    /** 보관 기간(30일) 안이고, 철회했던 회원이면 다시 동의한 뒤에 한 말인지 */
    private static boolean isUsableTime(Instant spokenAt, Optional<Instant> acceptedAgainAt, Instant now) {
        Instant keptAfter = ConversationMessage.keptAfter(now);
        boolean kept = spokenAt.isAfter(keptAfter);
        boolean beforeAcceptance = acceptedAgainAt.isPresent() && spokenAt.isBefore(acceptedAgainAt.get());
        return kept && !beforeAcceptance;
    }

    private static EncryptedField encrypt(MemoryCipher memoryCipher, ConversationMessage sourceMessage,
            PreferenceEvidence evidence) {
        PreferenceChange change = evidence.getChange();
        String payload = change.toPayload();
        return memoryCipher.encryptPreference(change.getKey(), evidence.getKind(), sourceMessage.getMessageId(), payload);
    }

    /** 글·음성 대화와 대화 요약 작업이 바뀐 선호를 알아채게 한다 */
    private void raiseContextRevision(UUID userId, Instant now) {
        memoryOrganizeRepository.createStateIfMissing(userId);
        ChatContextState chatContextState = memoryOrganizeRepository.findStateWithLock(userId).orElseThrow();
        chatContextState.raiseRevision(now);
    }

    /** 항목마다 아직 저장되지 않은 말 → 직접 말한 설정 → 다른 날 두 번 같았던 반응 순서로 정한다 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public LearnedPreferences findPreferences(UUID userId, List<PendingTurnRequest> pendingTurns) {
        Instant now = clock.instant();
        // 선호보다 먼저 읽는다. 그사이 저장이 끝나도 저장된 선호 쪽에서 보이게
        List<PendingTurnRequest> unsavedTurns = findUnsavedTurns(userId, pendingTurns, now);
        List<ConversationPreference> savedPreferences = conversationPreferenceRepository.findPreferences(userId);
        MemberPreferences memberPreferences = MemberPreferences.of(savedPreferences);
        Map<PreferenceKey, PreferenceChange> pendingChanges = findLatestChanges(unsavedTurns, memberPreferences);
        if (memberPreferences.isEmpty() && pendingChanges.isEmpty()) {
            return LearnedPreferences.empty();
        }
        requireCipher();

        MemoryCipher memoryCipher = MemoryCipher.of(fieldCipher, userId);
        List<PreferenceValue> preferenceValues = new ArrayList<>();
        for (PreferenceKey preferenceKey : PreferenceKey.values()) {
            PreferenceChange pendingChange = pendingChanges.get(preferenceKey);
            // 방금 지워 달라고 한 항목이면 저장된 선호도 쓰지 않는다
            Optional<PreferenceValue> preferenceValue = pendingChange != null
                    ? pendingChange.getValue()
                    : findSavedValue(memoryCipher, memberPreferences, preferenceKey, now);
            preferenceValue.ifPresent(preferenceValues::add);
        }
        return LearnedPreferences.of(preferenceValues);
    }

    private void requireCipher() {
        if (!fieldCipher.isConfigured()) {
            throw new BusinessException(ErrorCode.DATA_PROTECTION_UNAVAILABLE);
        }
    }

    /** 선호를 말했고, 아직 저장되지 않았고, 근거로 쓸 수 있는 시각인 말 */
    private List<PendingTurnRequest> findUnsavedTurns(UUID userId, List<PendingTurnRequest> pendingTurns, Instant now) {
        List<PendingTurnRequest> preferenceTurns = new ArrayList<>();
        List<UUID> turnIds = new ArrayList<>();
        for (PendingTurnRequest pendingTurn : pendingTurns) {
            if (!PreferenceChangeParser.parse(pendingTurn.getContent()).isEmpty()) {
                preferenceTurns.add(pendingTurn);
                turnIds.add(pendingTurn.getId());
            }
        }
        // 동의가 없으면 통화 중 발화도 쓰지 않는다
        if (preferenceTurns.isEmpty() || !conversationMemoryRepository.existsConversationConsent(userId)) {
            return List.of();
        }

        // 이미 저장된 말은 learnFrom이 처리하므로 빼고, 시각이 미래이거나 재동의 전인 말도 뺀다
        Set<UUID> savedIds = new HashSet<>();
        for (ConversationMessage savedMessage : conversationRepository.findMessagesByIds(userId, turnIds)) {
            savedIds.add(savedMessage.getMessageId());
        }
        Optional<Instant> acceptedAgainAt = findAcceptedAgainAt(userId);
        Instant latestAllowed = now.plus(CLOCK_SKEW);
        List<PendingTurnRequest> unsavedTurns = new ArrayList<>();
        for (PendingTurnRequest preferenceTurn : preferenceTurns) {
            Instant spokenAt = preferenceTurn.getSpokenAt();
            boolean timeAllowed = !spokenAt.isAfter(latestAllowed) && isUsableTime(spokenAt, acceptedAgainAt, now);
            if (timeAllowed && !savedIds.contains(preferenceTurn.getId())) {
                unsavedTurns.add(preferenceTurn);
            }
        }
        return unsavedTurns;
    }

    /** 항목마다 가장 나중에 한 말. 저장된 설정보다 먼저 한 말은 뺀다 */
    private static Map<PreferenceKey, PreferenceChange> findLatestChanges(List<PendingTurnRequest> unsavedTurns,
            MemberPreferences memberPreferences) {
        Map<PreferenceKey, PreferenceChange> latestChanges = new HashMap<>();
        Map<PreferenceKey, MessagePosition> latestPositions = new HashMap<>();
        for (PendingTurnRequest unsavedTurn : unsavedTurns) {
            MessagePosition position = MessagePosition.of(unsavedTurn.getId(), unsavedTurn.getSpokenAt());
            for (PreferenceChange change : PreferenceChangeParser.parse(unsavedTurn.getContent())) {
                PreferenceKey preferenceKey = change.getKey();
                MessagePosition latestPosition = latestPositions.get(preferenceKey);
                boolean latest = latestPosition == null || position.isAfter(latestPosition);
                if (latest && memberPreferences.isAfterExplicit(preferenceKey, position)) {
                    latestChanges.put(preferenceKey, change);
                    latestPositions.put(preferenceKey, position);
                }
            }
        }
        return latestChanges;
    }

    /** 저장된 선호 값. 풀리지 않는 행이 하나라도 있으면 그 항목은 짐작하지 않고 비워 둔다 */
    private static Optional<PreferenceValue> findSavedValue(MemoryCipher memoryCipher,
            MemberPreferences memberPreferences, PreferenceKey preferenceKey, Instant now) {
        try {
            Optional<ConversationPreference> explicitPreference = memberPreferences.findExplicit(preferenceKey);
            if (explicitPreference.isPresent()) {
                Optional<PreferenceValue> explicitValue = decrypt(memoryCipher, preferenceKey, explicitPreference.get());
                if (explicitValue.isPresent()) {
                    return explicitValue;
                }
            }
            if (!preferenceKey.isLearnedFromFeedback()) {
                return Optional.empty();
            }
            return findFeedbackValue(memoryCipher, memberPreferences, preferenceKey, now);
        } catch (BusinessException e) {
            return Optional.empty();
        }
    }

    /** 최근 반응 둘이 같을 때만 선호로 본다 */
    private static Optional<PreferenceValue> findFeedbackValue(MemoryCipher memoryCipher,
            MemberPreferences memberPreferences, PreferenceKey preferenceKey, Instant now) {
        List<ConversationPreference> decidingFeedback = memberPreferences.findDecidingFeedback(preferenceKey, now);
        if (decidingFeedback.isEmpty()) {
            return Optional.empty();
        }
        Set<Optional<PreferenceValue>> feedbackValues = new HashSet<>();
        for (ConversationPreference feedback : decidingFeedback) {
            Optional<PreferenceValue> feedbackValue = decrypt(memoryCipher, preferenceKey, feedback);
            feedbackValues.add(feedbackValue);
        }
        if (feedbackValues.size() > 1) {
            return Optional.empty();
        }
        return feedbackValues.iterator().next();
    }

    private static Optional<PreferenceValue> decrypt(MemoryCipher memoryCipher, PreferenceKey preferenceKey,
            ConversationPreference conversationPreference) {
        if (!conversationPreference.hasValue()) {
            return Optional.empty();
        }
        String payload = memoryCipher.decryptPreference(preferenceKey, conversationPreference.getKind(),
                conversationPreference.getSourceId(), conversationPreference.getEncryptedValue(),
                conversationPreference.getKeyVersion());
        PreferenceChange change = PreferenceChange.fromPayload(preferenceKey, payload)
                .orElseThrow(() -> new BusinessException(ErrorCode.DATA_DECRYPT_FAILED));
        return change.getValue();
    }

    /** 근거가 된 묶음이 지운 기억과 이어지는 선호만 고른다 */
    @Override
    @Transactional(timeout = TIMEOUT_SECONDS)
    public void forgetLearnedWith(UUID userId, UUID memoryId) {
        List<ConversationPreference> savedPreferences = conversationPreferenceRepository.findPreferences(userId);
        if (savedPreferences.isEmpty()) {
            return;
        }
        // 지운 기억(합쳐진 기억 포함)의 대화 묶음에서 배운 선호만 지운다
        List<String> mergedSourceKeys = memoryOrganizeRepository.findMergedSourceKeys(userId, memoryId);
        Set<String> forgottenSourceKeys = new HashSet<>(mergedSourceKeys);
        for (ConversationPreference savedPreference : savedPreferences) {
            String sourceKey = ConversationMemory.sourceKeyOfBatch(savedPreference.getSourceBatch());
            if (forgottenSourceKeys.contains(sourceKey)) {
                savedPreference.forget();
            }
        }
        conversationPreferenceRepository.savePreferences(savedPreferences);
    }

    @Override
    @Transactional(timeout = TIMEOUT_SECONDS)
    public void deletePreferences(UUID userId) {
        conversationPreferenceRepository.deleteAllPreferences(userId);
    }
}
