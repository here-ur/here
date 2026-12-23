package ur.here.memory.infrastructure;

import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.memory.domain.PrivacyConsent;
import ur.here.memory.domain.PrivacyConsentEvent;
import ur.here.memory.domain.enums.ConsentEventType;
import ur.here.memory.infrastructure.jpa.PrivacyConsentEventJpaRepository;
import ur.here.memory.infrastructure.jpa.PrivacyConsentJpaRepository;
import ur.here.memory.service.port.PrivacyConsentRepository;

/**
 * 개인정보 이용 동의 저장소 구현.
 */
@Component
@RequiredArgsConstructor
class PrivacyConsentRepositoryImpl implements PrivacyConsentRepository {

    private final PrivacyConsentJpaRepository privacyConsentJpaRepository;
    private final PrivacyConsentEventJpaRepository privacyConsentEventJpaRepository;

    /** 지금 동의 상태 */
    @Override
    public Optional<PrivacyConsent> findByUserId(UUID userId) {
        return privacyConsentJpaRepository.findById(userId);
    }

    /** 동의 상태 저장 */
    @Override
    public PrivacyConsent save(PrivacyConsent privacyConsent) {
        return privacyConsentJpaRepository.save(privacyConsent);
    }

    /** 동의 이력 저장 */
    @Override
    public PrivacyConsentEvent saveEvent(PrivacyConsentEvent privacyConsentEvent) {
        return privacyConsentEventJpaRepository.save(privacyConsentEvent);
    }

    /** 철회한 이력이 있는지 */
    @Override
    public boolean existsRevokedEvent(UUID userId) {
        return privacyConsentEventJpaRepository.existsByUserIdAndEventType(userId, ConsentEventType.REVOKED);
    }
}
