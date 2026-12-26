package ur.here.auth.service.port;

import java.time.Duration;
import java.util.UUID;

/**
 * API를 부를 때 쓰는 access token 발급.
 */
public interface AccessTokenIssuer {

    Duration VALID_FOR = Duration.ofHours(1);

    /** 서명 키가 없으면 BusinessException(LOGIN_UNAVAILABLE) */
    String issue(UUID userId, UUID sessionId);
}
