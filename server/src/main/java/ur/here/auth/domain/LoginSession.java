package ur.here.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.common.jpa.AssignedIdEntity;

/**
 * 기기(브라우저) 하나의 로그인(login_sessions).
 */
@Entity
@Table(name = "login_sessions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class LoginSession extends AssignedIdEntity<UUID> {

    /** 이 기간 동안 한 번도 갱신하지 않으면 다시 로그인해야 한다 */
    public static final Duration KEEP_FOR = Duration.ofDays(60);

    @Id
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    private LoginSession(UUID userId, Instant now) {
        this.id = UUID.randomUUID();
        this.userId = Objects.requireNonNull(userId, "userId");
        this.createdAt = now;
        extend(now);
    }

    public static LoginSession start(UUID userId, Instant now) {
        return new LoginSession(userId, now);
    }

    public boolean isActive(Instant now) {
        return revokedAt == null && now.isBefore(expiresAt);
    }

    /** 갱신했다. 유지 기간이 지금부터 새로 시작된다 */
    public void extend(Instant now) {
        this.lastUsedAt = now;
        this.expiresAt = now.plus(KEEP_FOR);
    }

    public void revoke(Instant now) {
        if (revokedAt == null) {
            this.revokedAt = now;
        }
    }
}
