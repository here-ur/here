package ur.here.memory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.memory.domain.enums.ConsentEventType;

/**
 * 동의 이력(privacy_consent_events). 동의하거나 철회할 때마다 한 줄씩 쌓고 고치지 않는다.
 */
@Entity
@Table(name = "privacy_consent_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class PrivacyConsentEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "event_type")
    private ConsentEventType eventType;

    private String version;

    @Column(name = "privacy_accepted")
    private boolean privacyAccepted;

    @Column(name = "sensitive_accepted")
    private boolean sensitiveAccepted;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "recorded_at")
    private Instant recordedAt;

    /** 방금 바뀐 동의 상태를 그대로 남긴다 */
    public static PrivacyConsentEvent record(PrivacyConsent privacyConsent, Instant now) {
        PrivacyConsentEvent event = new PrivacyConsentEvent();
        event.userId = privacyConsent.getUserId();
        event.eventType = privacyConsent.isRevoked() ? ConsentEventType.REVOKED : ConsentEventType.ACCEPTED;
        event.version = privacyConsent.getVersion();
        event.privacyAccepted = privacyConsent.isPrivacyAccepted();
        event.sensitiveAccepted = privacyConsent.isSensitiveAccepted();
        event.acceptedAt = privacyConsent.getAcceptedAt();
        event.revokedAt = privacyConsent.getRevokedAt();
        event.recordedAt = now;
        return event;
    }
}
