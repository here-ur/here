package ur.here.memory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 회원의 지금 동의 상태(privacy_consents). 회원당 하나이고, 바뀐 이력은 PrivacyConsentEvent에 따로 쌓는다.
 */
@Entity
@Table(name = "privacy_consents")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class PrivacyConsent {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    /** 동의한 문구의 버전 */
    private String version;

    @Column(name = "privacy_accepted")
    private boolean privacyAccepted;

    @Column(name = "sensitive_accepted")
    private boolean sensitiveAccepted;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    /** 철회한 시각. 비어 있으면 동의 중 */
    @Column(name = "revoked_at")
    private Instant revokedAt;

    private PrivacyConsent(UUID userId, String version, Instant now) {
        this.userId = userId;
        this.version = version;
        this.privacyAccepted = true;
        this.sensitiveAccepted = true;
        this.acceptedAt = now;
    }

    /** 필수 두 항목에 처음 동의했다 */
    public static PrivacyConsent accept(UUID userId, String version, Instant now) {
        return new PrivacyConsent(userId, version, now);
    }

    /** 이 버전에 동의한 상태인지 */
    public boolean isAccepted(String version) {
        return revokedAt == null && this.version.equals(version);
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    /** 새 버전에 동의했거나 철회했다가 다시 동의했다 */
    public void acceptAgain(String version, Instant now) {
        this.version = version;
        this.privacyAccepted = true;
        this.sensitiveAccepted = true;
        this.acceptedAt = now;
        this.revokedAt = null;
    }

    /** 동의를 철회한다 */
    public void revoke(Instant now) {
        this.revokedAt = now;
    }
}
