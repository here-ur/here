package ur.here.common.security;

import java.util.Objects;
import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * 로그인 확인과 회원 확인을 모두 통과한 요청의 주인. 컨트롤러는 매개변수로 이 값을 받는다.
 * 회원 데이터를 다룰 때는 이 회원 ID로 본인 것인지 Java에서 확인한다.
 */
@Getter
@EqualsAndHashCode
public final class AuthenticatedMember {

    private final UUID userId;

    private AuthenticatedMember(UUID userId) {
        this.userId = Objects.requireNonNull(userId, "userId");
    }

    static AuthenticatedMember of(UUID userId) {
        return new AuthenticatedMember(userId);
    }
}
