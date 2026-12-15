package ur.here.member.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * 회원. 지금은 로그인 확인에 필요한 것(회원 ID, 탈퇴 신청 시각)만 매핑한다. 필요한 열은 쓰는 API를 옮길 때 더한다.
 */
@Entity
@Table(name = "members")
@Getter
@ToString
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class Member {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "withdrawn_at")
    private Instant withdrawnAt;

    private Member(UUID userId) {
        this.userId = Objects.requireNonNull(userId, "userId");
    }

    public static Member of(UUID userId) {
        return new Member(userId);
    }

    public boolean isWithdrawn() {
        return withdrawnAt != null;
    }

    public void withdraw(Instant at) {
        if (isWithdrawn()) {
            return;
        }
        this.withdrawnAt = Objects.requireNonNull(at, "at");
    }
}
