package ur.here.auth.fake;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import ur.here.auth.domain.LoginAccount;
import ur.here.auth.domain.SocialIdentity;
import ur.here.auth.service.port.LoginAccountRepository;

/** 로그인 계정 저장소의 인메모리 구현 */
public final class InMemoryLoginAccountRepository implements LoginAccountRepository {

    private final Map<UUID, LoginAccount> loginAccounts = new ConcurrentHashMap<>();
    private final Map<UUID, SocialIdentity> socialIdentities = new ConcurrentHashMap<>();

    public int accountCount() {
        return loginAccounts.size();
    }

    @Override
    public Optional<LoginAccount> findBySocialIdentity(String provider, String providerId) {
        for (SocialIdentity socialIdentity : socialIdentities.values()) {
            boolean sameProvider = socialIdentity.getProvider().equals(provider);
            if (sameProvider && socialIdentity.getProviderId().equals(providerId)) {
                return Optional.of(loginAccounts.get(socialIdentity.getUserId()));
            }
        }
        return Optional.empty();
    }

    @Override
    public LoginAccount saveAccount(LoginAccount loginAccount) {
        loginAccounts.put(loginAccount.getId(), loginAccount);
        return loginAccount;
    }

    @Override
    public SocialIdentity saveIdentity(SocialIdentity socialIdentity) {
        socialIdentities.put(socialIdentity.getId(), socialIdentity);
        return socialIdentity;
    }
}
