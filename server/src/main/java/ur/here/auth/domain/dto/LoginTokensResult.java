package ur.here.auth.domain.dto;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.auth.domain.RefreshTokenSecret;

/** 새로 발급한 토큰 한 쌍. 로그에 찍히지 않게 toString을 만들지 않는다 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class LoginTokensResult {

    private final String accessToken;
    private final RefreshTokenSecret refreshToken;

    public static LoginTokensResult of(String accessToken, RefreshTokenSecret refreshToken) {
        return new LoginTokensResult(accessToken, refreshToken);
    }
}
