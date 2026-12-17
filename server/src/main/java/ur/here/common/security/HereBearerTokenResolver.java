package ur.here.common.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;

/**
 * Authorization 헤더에서 토큰을 꺼낸다. 형식이 틀리거나 너무 길면 토큰이 없는 것으로 본다(→ "로그인이 필요해요.").
 * Next의 requireMember와 같은 규칙: "Bearer <공백 없는 값>", 대소문자 무시, 8192자 이하.
 * 쿼리 문자열·폼 값의 토큰은 받지 않는다(로그·주소창에 남지 않게).
 */
final class HereBearerTokenResolver implements BearerTokenResolver {

    static final int MAX_TOKEN_LENGTH = 8192;

    private static final Pattern BEARER = Pattern.compile("^Bearer (\\S+)$", Pattern.CASE_INSENSITIVE);

    @Override
    public String resolve(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null) {
            return null;
        }
        Matcher matcher = BEARER.matcher(header);
        if (!matcher.matches()) {
            return null;
        }
        String token = matcher.group(1);
        return token.length() > MAX_TOKEN_LENGTH ? null : token;
    }
}
