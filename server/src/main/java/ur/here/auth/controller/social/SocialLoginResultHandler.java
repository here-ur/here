package ur.here.auth.controller.social;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import ur.here.auth.controller.RefreshCookie;
import ur.here.auth.controller.port.SocialLoginService;
import ur.here.auth.domain.dto.LoginTokensResult;
import ur.here.common.exception.BusinessException;

/**
 * 카카오·구글에서 돌아온 사람을 앱으로 보낸다. 실패하면 앱이 안내할 수 있게 정해진 코드만 붙인다(/auth/callback?login=cancelled).
 * 돌아갈 주소는 서버 설정값만 쓰고, 카카오·구글의 오류 원문은 앱과 로그에 남기지 않는다.
 */
@RequiredArgsConstructor
final class SocialLoginResultHandler implements AuthenticationSuccessHandler, AuthenticationFailureHandler {

    private static final Logger log = LoggerFactory.getLogger(SocialLoginResultHandler.class);

    /** 취소·실패를 안내하는 앱 화면 */
    private static final String RESULT_PATH = "/auth/callback?login=";
    private static final String CANCELLED = "cancelled";
    private static final String WITHDRAWN = "withdrawn";
    private static final String FAILED = "failed";

    private static final Pattern ERROR_CODE = Pattern.compile("[a-z_]{1,50}");

    private final SocialLoginService socialLoginService;
    private final String appOrigin;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
            Authentication authentication) throws IOException {
        OAuth2AuthenticationToken socialUser = (OAuth2AuthenticationToken) authentication;
        String provider = socialUser.getAuthorizedClientRegistrationId();
        Optional<LoginTokensResult> optionalTokens;
        try {
            optionalTokens = socialLoginService.login(provider, socialUser.getName());
        } catch (RuntimeException e) {
            log.error("[소셜 로그인] 계정 처리 실패 provider={} cause={}", provider, BusinessException.causeOf(e));
            redirectWithResult(response, FAILED);
            return;
        }
        if (optionalTokens.isEmpty()) {
            redirectWithResult(response, WITHDRAWN);
            return;
        }
        String refreshCookie = RefreshCookie.of(optionalTokens.get().getRefreshToken());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie);
        response.sendRedirect(appOrigin + "/");
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException exception) throws IOException {
        String errorCode = errorCodeOf(exception);
        if (errorCode.equals(OAuth2ErrorCodes.ACCESS_DENIED)) {
            redirectWithResult(response, CANCELLED);
            return;
        }
        log.warn("[소셜 로그인] 실패 cause={}", errorCode);
        redirectWithResult(response, FAILED);
    }

    void redirectAsFailed(HttpServletResponse response) throws IOException {
        redirectWithResult(response, FAILED);
    }

    private void redirectWithResult(HttpServletResponse response, String result) throws IOException {
        response.sendRedirect(appOrigin + RESULT_PATH + result);
    }

    /** 오류 코드는 주소로도 들어올 수 있어, 정해진 모양(invalid_client 등)이 아니면 남기지 않는다 */
    private static String errorCodeOf(AuthenticationException exception) {
        if (exception instanceof OAuth2AuthenticationException oauthException) {
            String errorCode = oauthException.getError().getErrorCode();
            if (ERROR_CODE.matcher(errorCode).matches()) {
                return errorCode;
            }
        }
        return "unknown";
    }
}
