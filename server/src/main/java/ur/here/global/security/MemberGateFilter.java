package ur.here.global.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;
import ur.here.global.error.BusinessException;
import ur.here.global.error.ErrorCode;
import ur.here.member.domain.MemberRepository;
import ur.here.member.domain.Member;

/**
 * 토큰 확인을 통과한 요청이 실제 회원인지, 탈퇴하지 않았는지 확인한다.
 * 탈퇴하면 세션을 모두 지우지만, 이미 받은 토큰이 만료 전이어도 쓰지 못하게 여기서 막는다.
 * 통과하면 AuthenticatedMember를 요청에 붙여 컨트롤러가 매개변수로 받게 한다.
 */
final class MemberGateFilter extends OncePerRequestFilter {

    static final String ATTRIBUTE = AuthenticatedMember.class.getName();

    private final MemberRepository members;
    private final HandlerExceptionResolver resolver;

    MemberGateFilter(MemberRepository members, HandlerExceptionResolver resolver) {
        this.members = members;
        this.resolver = resolver;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // 크론 작업 경로는 회원 경로가 아니다(보안 설정에서 따로 막는다). 회원 조회로 DB를 부르지 않는다.
        return request.getRequestURI().startsWith("/api/internal/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken jwt)) {
            chain.doFilter(request, response); // 로그인이 필요 없는 경로(헬스 체크 등)
            return;
        }

        try {
            UUID userId = parseUserId(jwt.getToken().getSubject());
            Member member = find(userId);
            if (member.isWithdrawn()) {
                throw new BusinessException(ErrorCode.WITHDRAWN);
            }
            request.setAttribute(ATTRIBUTE, AuthenticatedMember.of(userId));
        } catch (BusinessException e) {
            // 응답은 GlobalExceptionHandler가 만든다
            resolver.resolveException(request, response, null, e);
            return;
        }
        chain.doFilter(request, response);
    }

    private Member find(UUID userId) {
        Optional<Member> member;
        try {
            member = members.findByUserId(userId);
        } catch (BusinessException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new BusinessException(ErrorCode.ACCOUNT_CHECK_UNEXPECTED, e);
        }
        return member.filter(m -> m.getUserId().equals(userId))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_MEMBER));
    }

    private static UUID parseUserId(String subject) {
        try {
            return UUID.fromString(subject);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(ErrorCode.LOGIN_EXPIRED, e);
        }
    }
}
