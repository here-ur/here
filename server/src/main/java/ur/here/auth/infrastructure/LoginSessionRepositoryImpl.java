package ur.here.auth.infrastructure;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.auth.domain.LoginSession;
import ur.here.auth.domain.RefreshToken;
import ur.here.auth.infrastructure.jpa.LoginSessionJpaRepository;
import ur.here.auth.infrastructure.jpa.RefreshTokenJpaRepository;
import ur.here.auth.service.port.LoginSessionRepository;

/** 로그인 세션 포트 구현 */
@RequiredArgsConstructor
@Component
class LoginSessionRepositoryImpl implements LoginSessionRepository {

    private final LoginSessionJpaRepository loginSessionJpaRepository;
    private final RefreshTokenJpaRepository refreshTokenJpaRepository;

    @Override
    public LoginSession saveSession(LoginSession loginSession) {
        return loginSessionJpaRepository.save(loginSession);
    }

    @Override
    public RefreshToken saveToken(RefreshToken refreshToken) {
        return refreshTokenJpaRepository.save(refreshToken);
    }

    @Override
    public Optional<LoginSession> findSessionWithLockByTokenHash(String tokenHash) {
        return loginSessionJpaRepository.findWithLockByTokenHash(tokenHash);
    }

    @Override
    public Optional<RefreshToken> findToken(String tokenHash) {
        return refreshTokenJpaRepository.findById(tokenHash);
    }

    @Override
    public int countTokensIssuedAfter(UUID sessionId, Instant issuedAfter) {
        return refreshTokenJpaRepository.countBySessionIdAndCreatedAtAfter(sessionId, issuedAfter);
    }

    @Override
    public void revokeSessionsByUserId(UUID userId, Instant revokedAt) {
        loginSessionJpaRepository.revokeByUserId(userId, revokedAt);
    }

    @Override
    public int deleteSessionsEndedAt(Instant now) {
        return loginSessionJpaRepository.deleteEndedAt(now);
    }

    @Override
    public void deleteTokensUsedBefore(Instant usedBefore) {
        refreshTokenJpaRepository.deleteUsedBefore(usedBefore);
    }
}
