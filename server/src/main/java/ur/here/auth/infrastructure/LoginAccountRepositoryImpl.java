package ur.here.auth.infrastructure;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.auth.domain.LoginAccount;
import ur.here.auth.domain.SocialIdentity;
import ur.here.auth.infrastructure.jpa.LoginAccountJpaRepository;
import ur.here.auth.infrastructure.jpa.SocialIdentityJpaRepository;
import ur.here.auth.service.port.LoginAccountRepository;

/** 로그인 계정 포트 구현 */
@RequiredArgsConstructor
@Component
class LoginAccountRepositoryImpl implements LoginAccountRepository {

    private final LoginAccountJpaRepository loginAccountJpaRepository;
    private final SocialIdentityJpaRepository socialIdentityJpaRepository;

    @Override
    public Optional<LoginAccount> findBySocialIdentity(String provider, String providerId) {
        return loginAccountJpaRepository.findBySocialIdentity(provider, providerId);
    }

    @Override
    public LoginAccount saveAccount(LoginAccount loginAccount) {
        return loginAccountJpaRepository.save(loginAccount);
    }

    @Override
    public SocialIdentity saveIdentity(SocialIdentity socialIdentity) {
        return socialIdentityJpaRepository.save(socialIdentity);
    }
}
