package ur.here.global.security;

import java.util.Objects;
import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;

/**
 * 로그인 확인과 회원 확인을 모두 통과한 요청의 주인. 컨트롤러는 매개변수로 이 값을 받는다.
 * DB는 이 회원 ID로 권한을 좁혀서 부른다(MemberScope).
 */
@Getter
@EqualsAndHashCode
@ToString
public final class AuthenticatedMember {

    private final UUID userId;

    private AuthenticatedMember(UUID userId) {
        this.userId = Objects.requireNonNull(userId, "userId");
    }

    static AuthenticatedMember of(UUID userId) {
        return new AuthenticatedMember(userId);
    }
}
