package ur.here.auth.service.port;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import ur.here.auth.domain.LoginSession;
import ur.here.auth.domain.RefreshToken;

/**
 * 로그인 세션과 refresh token 저장소.
 */
public interface LoginSessionRepository {

    LoginSession saveSession(LoginSession loginSession);

    RefreshToken saveToken(RefreshToken refreshToken);

    /** 이 토큰이 속한 세션. 트랜잭션이 끝날 때까지 같은 세션을 다른 요청이 갱신하지 못한다 */
    Optional<LoginSession> findSessionWithLockByTokenHash(String tokenHash);

    Optional<RefreshToken> findToken(String tokenHash);

    /** issuedAfter 뒤에 이 세션이 발급받은 토큰 수 */
    int countTokensIssuedAfter(UUID sessionId, Instant issuedAfter);

    /** 이 회원의 아직 끊기지 않은 세션을 모두 끊는다 */
    void revokeSessionsByUserId(UUID userId, Instant revokedAt);

    /** now에 이미 만료됐거나 끊긴 세션을 토큰과 함께 지운다. 지운 세션 수를 돌려준다 */
    int deleteSessionsEndedAt(Instant now);

    /** usedBefore 전에 쓴 토큰을 지운다 */
    void deleteTokensUsedBefore(Instant usedBefore);
}
