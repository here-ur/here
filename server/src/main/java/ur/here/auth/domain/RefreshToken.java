package ur.here.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.common.jpa.AssignedIdEntity;

/**
 * 발급한 refresh token(refresh_tokens). 해시만 저장하고, 원문은 회원의 쿠키에만 있다.
 */
@Entity
@Table(name = "refresh_tokens")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class RefreshToken extends AssignedIdEntity<String> {

    /** 쓴 토큰이 이 시간 안에 다시 오면 탭 두 개가 동시에 갱신한 것으로 본다 */
    public static final Duration REUSE_GRACE = Duration.ofSeconds(10);

    @Id
    @Column(name = "token_hash")
    private String tokenHash;

    @Column(name = "session_id")
    private UUID sessionId;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "used_at")
    private Instant usedAt;

    private RefreshToken(String tokenHash, UUID sessionId, Instant createdAt) {
        this.tokenHash = tokenHash;
        this.sessionId = sessionId;
        this.createdAt = createdAt;
    }

    public static RefreshToken issue(RefreshTokenSecret secret, UUID sessionId, Instant now) {
        return new RefreshToken(secret.hash(), sessionId, now);
    }

    @Override
    public String getId() {
        return tokenHash;
    }

    /** 이미 쓴 토큰이 뒤늦게 다시 왔는지. 누군가 훔쳐 간 토큰일 수 있다 */
    public boolean isReplayed(Instant now) {
        return usedAt != null && now.isAfter(usedAt.plus(REUSE_GRACE));
    }

    /** 처음 쓴 시각만 남긴다(다시 올 때마다 봐주는 시간이 늘어나지 않게) */
    public void use(Instant now) {
        if (usedAt == null) {
            this.usedAt = now;
        }
    }
}
