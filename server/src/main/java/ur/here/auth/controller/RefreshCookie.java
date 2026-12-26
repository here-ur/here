package ur.here.auth.controller;

import java.time.Duration;
import org.springframework.http.ResponseCookie;
import ur.here.auth.domain.LoginSession;
import ur.here.auth.domain.RefreshTokenSecret;

/**
 * refresh token을 담는 쿠키. 자바스크립트가 읽을 수 없고, 같은 사이트의 로그인 주소로만 전송된다.
 */
public final class RefreshCookie {

    static final String NAME = "here_refresh";
    private static final String PATH = "/api/auth";

    private RefreshCookie() {
    }

    public static String of(RefreshTokenSecret refreshToken) {
        return cookie(refreshToken.getText(), LoginSession.KEEP_FOR);
    }

    /** 브라우저에서 쿠키를 지운다 */
    static String cleared() {
        return cookie("", Duration.ZERO);
    }

    private static String cookie(String value, Duration maxAge) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path(PATH)
                .maxAge(maxAge)
                .build()
                .toString();
    }
}
