package ur.here.auth.controller.social;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.core.endpoint.PkceParameterNames;
import org.springframework.security.oauth2.core.oidc.endpoint.OidcParameterNames;
import org.springframework.web.util.WebUtils;

/**
 * 로그인을 시작할 때 만든 state·nonce·PKCE 값을 돌아올 때까지 쿠키에 담아 둔다(서버 세션을 쓰지 않는다).
 * 카카오에서 돌아오는 요청에는 Strict 쿠키가 오지 않아 이 쿠키만 Lax다. 로그인 권한은 없다.
 * 이름이 __Host-로 시작하면 다른 하위 도메인이 이 쿠키를 심을 수 없어, 남이 시작한 로그인을 끼워 넣지 못한다.
 */
@RequiredArgsConstructor
final class LoginRequestCookieRepository implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    static final String NAME = "__Host-here_login";
    private static final Duration KEEP_FOR = Duration.ofMinutes(10);
    /** 담는 값은 모두 base64url이나 공급자 이름이라 점이 들어가지 않는다 */
    private static final String SEPARATOR = ".";
    private static final int PART_COUNT = 4;

    private final ClientRegistrationRepository socialProviders;

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        Cookie cookie = WebUtils.getCookie(request, NAME);
        if (cookie == null) {
            return null;
        }
        String[] parts = cookie.getValue().split("\\.", -1);
        if (parts.length != PART_COUNT) {
            return null;
        }
        String provider = parts[0];
        ClientRegistration registration = socialProviders.findByRegistrationId(provider);
        if (registration == null) {
            return null;
        }
        return restore(registration, parts[1], parts[2], parts[3]);
    }

    @Override
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest authorizationRequest, HttpServletRequest request,
            HttpServletResponse response) {
        if (authorizationRequest == null) {
            addCookie(response, "", Duration.ZERO);
            return;
        }
        String provider = authorizationRequest.getAttribute(OAuth2ParameterNames.REGISTRATION_ID);
        String nonce = authorizationRequest.getAttribute(OidcParameterNames.NONCE);
        String codeVerifier = authorizationRequest.getAttribute(PkceParameterNames.CODE_VERIFIER);
        String value = String.join(SEPARATOR, provider, authorizationRequest.getState(), nonce, codeVerifier);
        addCookie(response, value, KEEP_FOR);
    }

    /** 한 번 돌아오면 성공하든 실패하든 지운다 */
    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request, HttpServletResponse response) {
        OAuth2AuthorizationRequest authorizationRequest = loadAuthorizationRequest(request);
        addCookie(response, "", Duration.ZERO);
        return authorizationRequest;
    }

    /** 주소와 앱 ID는 쿠키가 아니라 서버 설정에서 다시 채운다 */
    private static OAuth2AuthorizationRequest restore(ClientRegistration registration, String state, String nonce,
            String codeVerifier) {
        Map<String, Object> attributes = Map.of(
                OAuth2ParameterNames.REGISTRATION_ID, registration.getRegistrationId(),
                OidcParameterNames.NONCE, nonce,
                PkceParameterNames.CODE_VERIFIER, codeVerifier);
        return OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri(registration.getProviderDetails().getAuthorizationUri())
                .clientId(registration.getClientId())
                .redirectUri(registration.getRedirectUri())
                .scopes(registration.getScopes())
                .state(state)
                .attributes(attributes)
                .build();
    }

    private static void addCookie(HttpServletResponse response, String value, Duration maxAge) {
        ResponseCookie cookie = ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .path("/")
                .maxAge(maxAge)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
