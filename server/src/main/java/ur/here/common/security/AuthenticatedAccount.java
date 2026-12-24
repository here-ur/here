package ur.here.common.security;

import java.util.Objects;
import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * 로그인은 했지만 회원인지는 아직 모르는 계정. 가입 확인·가입·탈퇴·탈퇴 취소처럼
 * 회원이 아니거나 탈퇴한 사람도 부르는 API만 쓴다. 그 밖의 API는 AuthenticatedMember를 받는다.
 */
@Getter
@EqualsAndHashCode
public final class AuthenticatedAccount {

    private final UUID userId;

    private AuthenticatedAccount(UUID userId) {
        this.userId = Objects.requireNonNull(userId, "userId");
    }

    static AuthenticatedAccount of(UUID userId) {
        return new AuthenticatedAccount(userId);
    }
}
