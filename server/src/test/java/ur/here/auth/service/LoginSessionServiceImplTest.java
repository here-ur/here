package ur.here.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ur.here.auth.domain.RefreshToken;
import ur.here.auth.domain.RefreshTokenSecret;
import ur.here.auth.domain.dto.LoginTokensResult;
import ur.here.auth.fake.FakeAccessTokenIssuer;
import ur.here.auth.fake.InMemoryLoginSessionRepository;
import ur.here.common.exception.RetryLaterException;
import ur.here.common.fake.FakeClock;

class LoginSessionServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-12-16T03:00:00Z");

    private final UUID userId = UUID.randomUUID();
    private InMemoryLoginSessionRepository loginSessionRepository;
    private FakeClock clock;
    private LoginSessionServiceImpl loginSessionService;

    @BeforeEach
    void setUp() {
        loginSessionRepository = new InMemoryLoginSessionRepository();
        clock = new FakeClock(NOW);
        loginSessionService = new LoginSessionServiceImpl(loginSessionRepository, new FakeAccessTokenIssuer(), clock);
    }

    @Test
    void 갱신하면_같은_회원의_새_토큰을_받는다() {
        // given
        RefreshTokenSecret firstToken = login();

        // when
        LoginTokensResult loginTokens = loginSessionService.refresh(firstToken).orElseThrow();

        // then
        assertThat(loginTokens.getAccessToken()).isEqualTo("access-" + userId);
        assertThat(loginTokens.getRefreshToken().getText()).isNotEqualTo(firstToken.getText());
    }

    @Test
    void 저장소에는_refresh_token_원문이_남지_않는다() {
        // given / when
        RefreshTokenSecret firstToken = login();

        // then
        assertThat(loginSessionRepository.savedTokens())
                .extracting(RefreshToken::getTokenHash)
                .containsExactly(firstToken.hash())
                .doesNotContain(firstToken.getText());
    }

    @Test
    void 탭_두_개가_10초_안에_같은_토큰으로_갱신하면_둘_다_된다() {
        // given
        RefreshTokenSecret firstToken = login();
        LoginTokensResult firstTab = loginSessionService.refresh(firstToken).orElseThrow();
        clock.advance(Duration.ofSeconds(10));

        // when
        Optional<LoginTokensResult> secondTab = loginSessionService.refresh(firstToken);

        // then
        assertThat(secondTab).isPresent();
        assertThat(loginSessionService.refresh(firstTab.getRefreshToken())).isPresent();
    }

    @Test
    void 이미_쓴_토큰이_10초_뒤에_다시_오면_새_토큰까지_못_쓰게_한다() {
        // given
        RefreshTokenSecret firstToken = login();
        LoginTokensResult loginTokens = loginSessionService.refresh(firstToken).orElseThrow();
        clock.advance(Duration.ofSeconds(11));

        // when
        Optional<LoginTokensResult> replayed = loginSessionService.refresh(firstToken);

        // then
        assertThat(replayed).isEmpty();
        assertThat(loginSessionService.refresh(loginTokens.getRefreshToken())).isEmpty();
    }

    @Test
    void 쓴_토큰을_되풀이해_보내도_10초가_늘어나지_않는다() {
        // given
        RefreshTokenSecret firstToken = login();
        loginSessionService.refresh(firstToken);
        clock.advance(Duration.ofSeconds(8));
        loginSessionService.refresh(firstToken);
        clock.advance(Duration.ofSeconds(8));

        // when
        Optional<LoginTokensResult> replayed = loginSessionService.refresh(firstToken);

        // then
        assertThat(replayed).isEmpty();
    }

    @Test
    void 한_기기를_끊어도_같은_회원의_다른_기기는_유지된다() {
        // given
        RefreshTokenSecret phone = login();
        RefreshTokenSecret laptop = login();

        // when
        loginSessionService.logout(phone);

        // then
        assertThat(loginSessionService.refresh(phone)).isEmpty();
        assertThat(loginSessionService.refresh(laptop)).isPresent();
    }

    @Test
    void 육십일_동안_쓰지_않으면_다시_로그인해야_한다() {
        // given
        RefreshTokenSecret firstToken = login();
        clock.advance(Duration.ofDays(60));

        // when
        Optional<LoginTokensResult> loginTokens = loginSessionService.refresh(firstToken);

        // then
        assertThat(loginTokens).isEmpty();
    }

    @Test
    void 갱신할_때마다_육십일이_새로_시작된다() {
        // given
        RefreshTokenSecret firstToken = login();
        clock.advance(Duration.ofDays(59));
        LoginTokensResult loginTokens = loginSessionService.refresh(firstToken).orElseThrow();
        clock.advance(Duration.ofDays(59));

        // when
        Optional<LoginTokensResult> nextTokens = loginSessionService.refresh(loginTokens.getRefreshToken());

        // then
        assertThat(nextTokens).isPresent();
    }

    @Test
    void 모르는_토큰으로는_갱신할_수_없다() {
        // given
        RefreshTokenSecret unknownToken = RefreshTokenSecret.random();

        // when
        Optional<LoginTokensResult> loginTokens = loginSessionService.refresh(unknownToken);

        // then
        assertThat(loginTokens).isEmpty();
    }

    @Test
    void 일분에_너무_많이_갱신하면_잠시_막고_로그인은_유지한다() {
        // given: 로그인할 때 받은 토큰까지 30개
        RefreshTokenSecret currentToken = login();
        for (int i = 0; i < 29; i++) {
            currentToken = loginSessionService.refresh(currentToken).orElseThrow().getRefreshToken();
        }
        RefreshTokenSecret lastToken = currentToken;

        // when / then
        assertThatThrownBy(() -> loginSessionService.refresh(lastToken)).isInstanceOf(RetryLaterException.class);
        clock.advance(Duration.ofMinutes(1));
        assertThat(loginSessionService.refresh(lastToken)).isPresent();
    }

    @Test
    void 모든_기기에서_로그아웃해도_다른_회원은_그대로다() {
        // given
        RefreshTokenSecret phone = login();
        RefreshTokenSecret laptop = login();
        RefreshTokenSecret otherMember = loginSessionService.start(UUID.randomUUID()).getRefreshToken();

        // when
        loginSessionService.logoutAllDevices(userId);

        // then
        assertThat(loginSessionService.refresh(phone)).isEmpty();
        assertThat(loginSessionService.refresh(laptop)).isEmpty();
        assertThat(loginSessionService.refresh(otherMember)).isPresent();
    }

    @Test
    void 정리해도_이미_쓴_토큰이_늦게_다시_오면_세션을_끊는다() {
        // given: 훔친 쪽이 먼저 갱신하고, 원래 기기는 며칠 뒤에 갱신한다
        RefreshTokenSecret firstToken = login();
        LoginTokensResult stolen = loginSessionService.refresh(firstToken).orElseThrow();
        clock.advance(Duration.ofDays(5));
        loginSessionService.deleteEndedSessions();

        // when
        loginSessionService.refresh(firstToken);

        // then
        assertThat(loginSessionService.refresh(stolen.getRefreshToken())).isEmpty();
    }

    private RefreshTokenSecret login() {
        LoginTokensResult loginTokens = loginSessionService.start(userId);
        return loginTokens.getRefreshToken();
    }
}
