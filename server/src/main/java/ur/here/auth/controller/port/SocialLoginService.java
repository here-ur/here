package ur.here.auth.controller.port;

import java.util.Optional;
import ur.here.auth.domain.dto.LoginTokensResult;

/**
 * 카카오·구글로 확인된 사람을 로그인시킨다.
 */
public interface SocialLoginService {

    /** 처음 온 사람이면 로그인 계정을 만든다. 탈퇴가 확정돼 막힌 계정이면 비어 있다 */
    Optional<LoginTokensResult> login(String provider, String providerId);
}
