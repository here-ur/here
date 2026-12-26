package ur.here.auth.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.auth.controller.port.LoginSessionService;
import ur.here.auth.controller.port.SocialLoginService;
import ur.here.auth.domain.LoginAccount;
import ur.here.auth.domain.SocialIdentity;
import ur.here.auth.domain.dto.LoginTokensResult;
import ur.here.auth.service.port.LoginAccountRepository;

/**
 * 카카오·구글 로그인. 회원 등록은 앱이 로그인한 뒤 따로 부른다(POST /api/member).
 */
@Service
@RequiredArgsConstructor
public class SocialLoginServiceImpl implements SocialLoginService {

    private final LoginAccountRepository loginAccountRepository;
    private final LoginSessionService loginSessionService;
    private final Clock clock;

    @Override
    @Transactional
    public Optional<LoginTokensResult> login(String provider, String providerId) {
        Instant now = clock.instant();
        LoginAccount loginAccount = loginAccountRepository.findBySocialIdentity(provider, providerId)
                .orElseGet(() -> createAccount(provider, providerId, now));
        if (loginAccount.isBanned(now)) {
            return Optional.empty();
        }
        LoginTokensResult loginTokens = loginSessionService.start(loginAccount.getId());
        return Optional.of(loginTokens);
    }

    /** 같은 사람이 동시에 처음 로그인하면 유니크 제약 때문에 하나만 만들어지고, 다른 하나는 실패해 다시 시도한다 */
    private LoginAccount createAccount(String provider, String providerId, Instant now) {
        LoginAccount newAccount = LoginAccount.create(now);
        LoginAccount loginAccount = loginAccountRepository.saveAccount(newAccount);
        SocialIdentity socialIdentity = SocialIdentity.connect(loginAccount, provider, providerId, now);
        loginAccountRepository.saveIdentity(socialIdentity);
        return loginAccount;
    }
}
