package ur.here.memory.service.port;

import java.util.Optional;
import java.util.UUID;
import ur.here.memory.domain.PrivacyConsent;
import ur.here.memory.domain.PrivacyConsentEvent;

/**
 * 개인정보 이용 동의 저장소.
 */
public interface PrivacyConsentRepository {

    /** 회원의 지금 동의 상태 */
    Optional<PrivacyConsent> findByUserId(UUID userId);

    /** 동의 상태를 저장한다 */
    PrivacyConsent save(PrivacyConsent privacyConsent);

    /** 동의 이력을 한 줄 쌓는다 */
    PrivacyConsentEvent saveEvent(PrivacyConsentEvent privacyConsentEvent);

    /** 동의를 철회한 적이 있는지(그 뒤 다시 동의했어도 true) */
    boolean existsRevokedEvent(UUID userId);
}
