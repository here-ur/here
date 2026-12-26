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
 * 로그인 계정에 연결된 카카오·구글 계정(auth.identities). 이름과 이메일은 받지 않는다.
 */
@Entity
@Table(name = "identities", schema = "auth")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class SocialIdentity extends AssignedIdEntity<UUID> {

    @Id
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    /** kakao 또는 google */
    private String provider;

    /** 카카오 회원번호, 구글 계정 ID. 카카오 회원번호는 카카오 앱마다 다르다 */
    @Column(name = "provider_id")
    private String providerId;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    private SocialIdentity(LoginAccount loginAccount, String provider, String providerId, Instant now) {
        this.id = UUID.randomUUID();
        this.userId = loginAccount.getId();
        this.provider = provider;
        this.providerId = providerId;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static SocialIdentity connect(LoginAccount loginAccount, String provider, String providerId, Instant now) {
        return new SocialIdentity(loginAccount, provider, providerId, now);
    }
}
