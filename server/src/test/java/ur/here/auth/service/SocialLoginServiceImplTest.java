package ur.here.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ur.here.auth.domain.dto.LoginTokensResult;
import ur.here.auth.fake.FakeAccessTokenIssuer;
import ur.here.auth.fake.InMemoryLoginAccountRepository;
import ur.here.auth.fake.InMemoryLoginSessionRepository;
import ur.here.common.fake.FakeClock;

class SocialLoginServiceImplTest {

    private InMemoryLoginAccountRepository loginAccountRepository;
    private SocialLoginServiceImpl socialLoginService;

    @BeforeEach
    void setUp() {
        FakeClock clock = new FakeClock(Instant.parse("2026-12-16T03:00:00Z"));
        LoginSessionServiceImpl loginSessionService = new LoginSessionServiceImpl(
                new InMemoryLoginSessionRepository(), new FakeAccessTokenIssuer(), clock);
        loginAccountRepository = new InMemoryLoginAccountRepository();
        socialLoginService = new SocialLoginServiceImpl(loginAccountRepository, loginSessionService, clock);
    }

    @Test
    void 같은_카카오_계정으로_다시_로그인하면_같은_회원이다() {
        // given
        LoginTokensResult first = socialLoginService.login("kakao", "100").orElseThrow();

        // when
        LoginTokensResult second = socialLoginService.login("kakao", "100").orElseThrow();

        // then: FakeAccessTokenIssuer의 토큰에는 회원 ID가 들어 있다
        assertThat(second.getAccessToken()).isEqualTo(first.getAccessToken());
        assertThat(loginAccountRepository.accountCount()).isEqualTo(1);
    }

    @Test
    void 카카오와_구글의_번호가_같아도_다른_사람이다() {
        // given
        LoginTokensResult kakao = socialLoginService.login("kakao", "100").orElseThrow();

        // when
        LoginTokensResult google = socialLoginService.login("google", "100").orElseThrow();

        // then
        assertThat(google.getAccessToken()).isNotEqualTo(kakao.getAccessToken());
    }
}
