package ur.here.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.auth.controller.port.LoginSessionService;
import ur.here.auth.domain.LoginSession;
import ur.here.auth.domain.RefreshToken;
import ur.here.auth.domain.RefreshTokenSecret;
import ur.here.auth.domain.dto.LoginTokensResult;
import ur.here.auth.service.port.AccessTokenIssuer;
import ur.here.auth.service.port.LoginSessionRepository;
import ur.here.common.exception.ErrorCode;
import ur.here.common.exception.RetryLaterException;

@Service
@RequiredArgsConstructor
public class LoginSessionServiceImpl implements LoginSessionService {

    private static final Logger log = LoggerFactory.getLogger(LoginSessionServiceImpl.class);

    /** 세션 하나가 이 시간 동안 갱신할 수 있는 횟수. 탭을 여러 개 새로고침해도 넉넉하다 */
    private static final Duration REFRESH_WINDOW = Duration.ofMinutes(1);
    private static final int MAX_REFRESHES = 30;

    private final LoginSessionRepository loginSessionRepository;
    private final AccessTokenIssuer accessTokenIssuer;
    private final Clock clock;

    @Override
    @Transactional
    public LoginTokensResult start(UUID userId) {
        Instant now = clock.instant();
        LoginSession newSession = LoginSession.start(userId, now);
        LoginSession loginSession = loginSessionRepository.saveSession(newSession);
        return issueTokens(loginSession, now);
    }

    /** 다시 로그인해야 하는 경우를 예외로 던지지 않는다. 던지면 도난 의심으로 세션을 끊은 것까지 롤백된다 */
    @Override
    @Transactional
    public Optional<LoginTokensResult> refresh(RefreshTokenSecret refreshToken) {
        Instant now = clock.instant();
        String tokenHash = refreshToken.hash();
        Optional<LoginSession> optionalSession = loginSessionRepository.findSessionWithLockByTokenHash(tokenHash);
        if (optionalSession.isEmpty()) {
            return Optional.empty();
        }
        LoginSession loginSession = optionalSession.get();
        if (!loginSession.isActive(now)) {
            return Optional.empty();
        }
        RefreshToken sentToken = loginSessionRepository.findToken(tokenHash).orElseThrow();
        if (sentToken.isReplayed(now)) {
            loginSession.revoke(now);
            log.warn("[로그인 유지] 이미 쓴 토큰이 다시 와서 세션을 끊음");
            return Optional.empty();
        }
        requireRefreshAllowed(loginSession, now);

        sentToken.use(now);
        loginSession.extend(now);
        LoginTokensResult loginTokens = issueTokens(loginSession, now);
        return Optional.of(loginTokens);
    }

    @Override
    @Transactional
    public void logout(RefreshTokenSecret refreshToken) {
        Instant now = clock.instant();
        String tokenHash = refreshToken.hash();
        Optional<LoginSession> optionalSession = loginSessionRepository.findSessionWithLockByTokenHash(tokenHash);
        optionalSession.ifPresent(loginSession -> loginSession.revoke(now));
    }

    @Override
    @Transactional
    public void logoutAllDevices(UUID userId) {
        loginSessionRepository.revokeSessionsByUserId(userId, clock.instant());
    }

    /**
     * 쓴 토큰은 쿠키의 유지 기간만큼 남긴다. 일찍 지우면 훔친 토큰이 먼저 쓰인 뒤 원래 기기가 며칠 만에 갱신할 때,
     * 이미 쓴 토큰인지 알 수 없어 훔친 쪽의 세션이 끊기지 않는다.
     */
    @Override
    @Transactional
    public int deleteEndedSessions() {
        Instant now = clock.instant();
        int deletedSessions = loginSessionRepository.deleteSessionsEndedAt(now);
        Instant usedBefore = now.minus(LoginSession.KEEP_FOR);
        loginSessionRepository.deleteTokensUsedBefore(usedBefore);
        return deletedSessions;
    }

    private void requireRefreshAllowed(LoginSession loginSession, Instant now) {
        Instant windowStart = now.minus(REFRESH_WINDOW);
        int issuedCount = loginSessionRepository.countTokensIssuedAfter(loginSession.getId(), windowStart);
        if (issuedCount >= MAX_REFRESHES) {
            throw new RetryLaterException(ErrorCode.LOGIN_TOO_MANY_REQUESTS, REFRESH_WINDOW.toSeconds());
        }
    }

    private LoginTokensResult issueTokens(LoginSession loginSession, Instant now) {
        RefreshTokenSecret refreshToken = RefreshTokenSecret.random();
        RefreshToken newToken = RefreshToken.issue(refreshToken, loginSession.getId(), now);
        loginSessionRepository.saveToken(newToken);
        String accessToken = accessTokenIssuer.issue(loginSession.getUserId(), loginSession.getId());
        return LoginTokensResult.of(accessToken, refreshToken);
    }
}
