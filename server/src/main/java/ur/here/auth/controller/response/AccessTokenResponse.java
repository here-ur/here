package ur.here.auth.controller.response;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.auth.domain.dto.LoginTokensResult;
import ur.here.auth.service.port.AccessTokenIssuer;

/** 앱은 메모리에만 두고, expiresInSeconds가 지나기 전에 갱신한다. refresh token은 쿠키로만 준다 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class AccessTokenResponse {

    private final String accessToken;
    private final long expiresInSeconds;

    public static AccessTokenResponse from(LoginTokensResult loginTokens) {
        long expiresInSeconds = AccessTokenIssuer.VALID_FOR.toSeconds();
        return new AccessTokenResponse(loginTokens.getAccessToken(), expiresInSeconds);
    }
}
