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
}
