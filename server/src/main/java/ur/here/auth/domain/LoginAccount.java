package ur.here.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.common.jpa.AssignedIdEntity;

/**
 * 로그인 계정(auth.users). Supabase가 만든 표를 그대로 쓴다. 이 ID가 곧 회원 ID다.
 */
@Entity
@Table(name = "users", schema = "auth")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class LoginAccount extends AssignedIdEntity<UUID> {

    @Id
    private UUID id;

    /** 이 시각까지 로그인을 막는다(탈퇴 확정). 막지 않았으면 null */
    @Column(name = "banned_until")
    private Instant bannedUntil;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    private LoginAccount(Instant now) {
        this.id = UUID.randomUUID();
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static LoginAccount create(Instant now) {
        return new LoginAccount(now);
    }

    public boolean isBanned(Instant now) {
        return bannedUntil != null && now.isBefore(bannedUntil);
    }
}
