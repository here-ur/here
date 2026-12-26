package ur.here.auth.fake;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import ur.here.auth.domain.LoginSession;
import ur.here.auth.domain.RefreshToken;
import ur.here.auth.service.port.LoginSessionRepository;

/** 로그인 세션 저장소의 인메모리 구현 */
public final class InMemoryLoginSessionRepository implements LoginSessionRepository {

    private final Map<UUID, LoginSession> loginSessions = new ConcurrentHashMap<>();
    private final Map<String, RefreshToken> refreshTokens = new ConcurrentHashMap<>();

    public Collection<RefreshToken> savedTokens() {
        return List.copyOf(refreshTokens.values());
    }

    @Override
    public LoginSession saveSession(LoginSession loginSession) {
        loginSessions.put(loginSession.getId(), loginSession);
        return loginSession;
    }

    @Override
    public RefreshToken saveToken(RefreshToken refreshToken) {
        refreshTokens.put(refreshToken.getTokenHash(), refreshToken);
        return refreshToken;
    }

    @Override
    public Optional<LoginSession> findSessionWithLockByTokenHash(String tokenHash) {
        Optional<RefreshToken> optionalToken = findToken(tokenHash);
        return optionalToken.map(refreshToken -> loginSessions.get(refreshToken.getSessionId()));
    }

    @Override
    public Optional<RefreshToken> findToken(String tokenHash) {
        return Optional.ofNullable(refreshTokens.get(tokenHash));
    }

    @Override
    public int countTokensIssuedAfter(UUID sessionId, Instant issuedAfter) {
        int count = 0;
        for (RefreshToken refreshToken : refreshTokens.values()) {
            boolean sameSession = refreshToken.getSessionId().equals(sessionId);
            if (sameSession && refreshToken.getCreatedAt().isAfter(issuedAfter)) {
                count++;
            }
        }
        return count;
    }

    @Override
    public void revokeSessionsByUserId(UUID userId, Instant revokedAt) {
        for (LoginSession loginSession : loginSessions.values()) {
            if (loginSession.getUserId().equals(userId)) {
                loginSession.revoke(revokedAt);
            }
        }
    }

    @Override
    public int deleteSessionsEndedAt(Instant now) {
        int sizeBefore = loginSessions.size();
        loginSessions.values().removeIf(loginSession -> !loginSession.isActive(now));
        refreshTokens.values().removeIf(refreshToken -> !loginSessions.containsKey(refreshToken.getSessionId()));
        return sizeBefore - loginSessions.size();
    }

    @Override
    public void deleteTokensUsedBefore(Instant usedBefore) {
        refreshTokens.values().removeIf(refreshToken -> isUsedBefore(refreshToken, usedBefore));
    }

    private static boolean isUsedBefore(RefreshToken refreshToken, Instant usedBefore) {
        Instant usedAt = refreshToken.getUsedAt();
        return usedAt != null && usedAt.isBefore(usedBefore);
    }
}
