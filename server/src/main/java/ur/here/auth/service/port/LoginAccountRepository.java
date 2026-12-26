package ur.here.auth.service.port;

import java.util.Optional;
import ur.here.auth.domain.LoginAccount;
import ur.here.auth.domain.SocialIdentity;

/**
 * 로그인 계정과 거기에 연결된 카카오·구글 계정 저장소.
 */
public interface LoginAccountRepository {

    Optional<LoginAccount> findBySocialIdentity(String provider, String providerId);

    LoginAccount saveAccount(LoginAccount loginAccount);

    SocialIdentity saveIdentity(SocialIdentity socialIdentity);
}
