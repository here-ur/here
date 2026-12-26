package ur.here.auth.controller;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ur.here.auth.controller.port.LoginSessionService;
import ur.here.auth.controller.response.AccessTokenResponse;
import ur.here.auth.domain.RefreshTokenSecret;
import ur.here.auth.domain.dto.LoginTokensResult;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

/**
 * 로그인 유지 API. access token이 만료된 뒤에도 부르므로 쿠키의 refresh token으로만 확인한다(앱은 Authorization을 붙이지 않는다).
 * 다른 사이트에서 부르는 것은 쿠키의 SameSite=Strict와 CORS 설정(허용한 화면 주소만)이 막는다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/auth")
public class LoginSessionController {

    private final LoginSessionService loginSessionService;

    /** 토큰을 새것으로 바꾼다. 앱을 열 때와 access token이 만료되기 전에 부른다 */
    @PostMapping("/refresh")
    public ResponseEntity<AccessTokenResponse> refresh(
            @CookieValue(name = RefreshCookie.NAME, required = false) String refreshCookie) {
        if (refreshCookie == null) {
            throw new BusinessException(ErrorCode.LOGIN_REQUIRED);
        }
        RefreshTokenSecret sentToken = RefreshTokenSecret.of(refreshCookie);
        Optional<LoginTokensResult> optionalTokens = refreshTokens(sentToken);
        // 실패해도 쿠키를 지우지 않는다. 그사이 다른 탭이 받은 새 쿠키를 지울 수 있다
        LoginTokensResult loginTokens = optionalTokens
                .orElseThrow(() -> new BusinessException(ErrorCode.LOGIN_EXPIRED));

        AccessTokenResponse response = AccessTokenResponse.from(loginTokens);
        String newCookie = RefreshCookie.of(loginTokens.getRefreshToken());
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, newCookie).body(response);
    }

    /** 이 기기에서 로그아웃한다 */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = RefreshCookie.NAME, required = false) String refreshCookie) {
        if (refreshCookie != null) {
            RefreshTokenSecret sentToken = RefreshTokenSecret.of(refreshCookie);
            endSession(sentToken);
        }
        String clearedCookie = RefreshCookie.cleared();
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, clearedCookie).build();
    }

    private Optional<LoginTokensResult> refreshTokens(RefreshTokenSecret sentToken) {
        try {
            return loginSessionService.refresh(sentToken);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.LOGIN_UNAVAILABLE);
        }
    }

    private void endSession(RefreshTokenSecret sentToken) {
        try {
            loginSessionService.logout(sentToken);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.LOGOUT_FAILED);
        }
    }
}
