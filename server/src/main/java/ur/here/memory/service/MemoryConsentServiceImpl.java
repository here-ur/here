package ur.here.memory.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.exception.VersionChangedException;
import ur.here.memory.controller.port.LearnedPreferenceService;
import ur.here.memory.controller.port.MemoryConsentService;
import ur.here.memory.domain.PrivacyConsent;
import ur.here.memory.domain.PrivacyConsentEvent;
import ur.here.memory.domain.dto.ConsentRequest;
import ur.here.memory.domain.dto.ConsentStatusResult;
import ur.here.memory.service.port.ConversationMemoryRepository;
import ur.here.memory.service.port.ConversationRepository;
import ur.here.memory.service.port.MemoryOrganizeRepository;
import ur.here.memory.service.port.PrivacyConsentRepository;
import ur.here.report.controller.port.ActivityService;

/**
 * 동의와 철회. 이력 남기기와 철회 뒤 지우기는 예전 DB 트리거가 하던 일이다. 제한 시간(5초)은 Next와 같다.
 */
@Service
@RequiredArgsConstructor
public class MemoryConsentServiceImpl implements MemoryConsentService {

    private static final int TIMEOUT_SECONDS = 5;

    private final PrivacyConsentRepository privacyConsentRepository;
    private final ConversationMemoryRepository conversationMemoryRepository;
    private final MemoryOrganizeRepository memoryOrganizeRepository;
    private final ConversationRepository conversationRepository;
    private final LearnedPreferenceService learnedPreferenceService;
    private final ActivityService activityService;
    private final MemoryProperties memoryProperties;
    private final Clock clock;

    /** 대화 기억 동의가 없으면 지금 버전으로 받아야 한다 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public ConsentStatusResult findConsentStatus(UUID userId) {
        if (!memoryProperties.isEnabled()) {
            return ConsentStatusResult.notNeeded();
        }
        boolean consented = conversationMemoryRepository.existsConversationConsent(userId);
        String currentVersion = conversationMemoryRepository.findCurrentConsentVersion()
                .orElseThrow(() -> new BusinessException(ErrorCode.CONSENT_STATUS_UNAVAILABLE));
        return ConsentStatusResult.of(!consented, currentVersion);
    }

    /** 동의했고 철회하지 않은 회원인지 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public boolean hasMemoryConsent(UUID userId) {
        return conversationMemoryRepository.existsMemoryConsent(userId);
    }

    /** 대화 저장까지 동의했고 철회하지 않은 회원인지 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public boolean hasConversationConsent(UUID userId) {
        return conversationMemoryRepository.existsConversationConsent(userId);
    }

    /** 이미 지금 버전에 동의한 회원이면 아무것도 바꾸지 않는다(동의한 시각과 이력이 그대로 남게) */
    @Override
    @Transactional(timeout = TIMEOUT_SECONDS)
    public void acceptConsent(UUID userId, ConsentRequest consentRequest) {
        String currentVersion = conversationMemoryRepository.findCurrentConsentVersion()
                .orElseThrow(() -> new BusinessException(ErrorCode.CONSENT_SAVE_FAILED));
        if (consentRequest.isForOtherVersion(currentVersion)) {
            throw new VersionChangedException(ErrorCode.CONSENT_VERSION_CHANGED, currentVersion);
        }
        if (!consentRequest.isComplete()) {
            throw new BusinessException(ErrorCode.CONSENT_ITEMS_REQUIRED);
        }

        conversationMemoryRepository.lockMember(userId);
        Instant now = clock.instant();
        Optional<PrivacyConsent> savedConsent = privacyConsentRepository.findByUserId(userId);
        if (savedConsent.isEmpty()) {
            PrivacyConsent firstConsent = PrivacyConsent.accept(userId, currentVersion, now);
            saveWithEvent(firstConsent, now);
            return;
        }
        PrivacyConsent privacyConsent = savedConsent.get();
        if (privacyConsent.isAccepted(currentVersion)) {
            return;
        }
        privacyConsent.acceptAgain(currentVersion, now);
        saveWithEvent(privacyConsent, now);
    }

    /** 이미 철회한 회원이면 이력은 더 쌓지 않는다. 지우는 일은 다시 해도 결과가 같다 */
    @Override
    @Transactional(timeout = TIMEOUT_SECONDS)
    public void withdrawConsent(UUID userId) {
        conversationMemoryRepository.lockMember(userId);
        Instant now = clock.instant();
        Optional<PrivacyConsent> savedConsent = privacyConsentRepository.findByUserId(userId);
        if (savedConsent.isPresent() && !savedConsent.get().isRevoked()) {
            PrivacyConsent privacyConsent = savedConsent.get();
            privacyConsent.revoke(now);
            saveWithEvent(privacyConsent, now);
        }

        // 철회하면 기억·정리 기록·선호·원문·활동을 모두 지운다(예전 DB 트리거가 하던 일, 멱등)
        conversationMemoryRepository.markAllDeleted(userId, now);
        memoryOrganizeRepository.deleteStateAndRuns(userId);
        learnedPreferenceService.deletePreferences(userId);
        conversationRepository.deleteBatches(userId);
        activityService.deleteActivity(userId);
    }

    private void saveWithEvent(PrivacyConsent privacyConsent, Instant now) {
        privacyConsentRepository.save(privacyConsent);
        PrivacyConsentEvent privacyConsentEvent = PrivacyConsentEvent.record(privacyConsent, now);
        privacyConsentRepository.saveEvent(privacyConsentEvent);
    }
}
