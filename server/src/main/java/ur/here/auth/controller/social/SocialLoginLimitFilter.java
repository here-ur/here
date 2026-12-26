package ur.here.auth.controller.social;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 로그인 시작과 콜백을 IP마다 1분에 60번(로그인 30번)으로 제한한다. 휴대폰 망은 여러 사람이 IP를 같이 쓰므로 넉넉히 둔다.
 * API 서버가 한 대라 메모리에서 센다. IP는 저장하거나 로그에 남기지 않는다.
 */
@RequiredArgsConstructor
final class SocialLoginLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(SocialLoginLimitFilter.class);

    static final int MAX_REQUESTS_PER_MINUTE = 60;
    /** Cloudflare가 실제 접속자 IP로 덮어쓰는 헤더. 이 서버는 터널로만 들어올 수 있어 믿는다 */
    private static final String CLIENT_IP_HEADER = "CF-Connecting-IP";
    private static final int SECONDS_PER_MINUTE = 60;

    private final SocialLoginResultHandler resultHandler;
    private final Clock clock;

    private final Map<String, Integer> requestCounts = new HashMap<>();
    private long countedMinute;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String clientIp = clientIpOf(request);
        int requestCount = countUp(clientIp);
        if (requestCount > MAX_REQUESTS_PER_MINUTE) {
            log.warn("[소셜 로그인] 요청이 많아 막음");
            resultHandler.redirectAsFailed(response);
            return;
        }
        chain.doFilter(request, response);
    }

    /** 분이 바뀌면 모두 비우므로 IP가 쌓이지 않는다 */
    private synchronized int countUp(String clientIp) {
        long currentMinute = clock.instant().getEpochSecond() / SECONDS_PER_MINUTE;
        if (currentMinute != countedMinute) {
            requestCounts.clear();
            countedMinute = currentMinute;
        }
        return requestCounts.merge(clientIp, 1, Integer::sum);
    }

    private static String clientIpOf(HttpServletRequest request) {
        String forwardedIp = request.getHeader(CLIENT_IP_HEADER);
        return forwardedIp == null ? request.getRemoteAddr() : forwardedIp;
    }
}
