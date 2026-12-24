package ur.here.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.member.domain.Member;
import ur.here.member.service.port.MemberRepository;

/**
 * 토큰 확인을 통과한 요청이 실제 회원인지, 탈퇴하지 않았는지 확인한다.
 * 탈퇴하면 세션을 모두 지우지만, 이미 받은 토큰이 만료 전이어도 쓰지 못하게 여기서 막는다.
 * 통과하면 AuthenticatedMember를 요청에 붙여 컨트롤러가 매개변수로 받게 한다.
 */
@RequiredArgsConstructor
final class MemberGateFilter extends OncePerRequestFilter {

    static final String ATTRIBUTE = AuthenticatedMember.class.getName();
    static final String ACCOUNT_ATTRIBUTE = AuthenticatedAccount.class.getName();

    /** 회원이 아니거나 탈퇴한 사람도 부르는 경로: 가입 확인·가입·탈퇴, 탈퇴 취소. 로그인 토큰은 똑같이 필요하다 */
    private static final Set<String> ACCOUNT_PATHS = Set.of("/api/member", "/api/member/withdrawal");

    private final MemberRepository memberRepository;
    private final HandlerExceptionResolver handlerExceptionResolver;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // 크론 작업 경로(보안 설정에서 따로 막는다)와 준비 중인 편지 API는 회원을 확인하지 않는다. 회원 조회로 DB를 부르지 않는다.
        String path = request.getRequestURI();
        return path.startsWith("/api/internal/") || path.equals("/api/report-letter");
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
            if (ACCOUNT_PATHS.contains(request.getRequestURI())) {
                request.setAttribute(ACCOUNT_ATTRIBUTE, AuthenticatedAccount.of(userId));
            } else {
                requireActiveMember(userId);
                request.setAttribute(ATTRIBUTE, AuthenticatedMember.of(userId));
            }
        } catch (BusinessException e) {
            // 응답은 GlobalExceptionHandler가 만든다
            handlerExceptionResolver.resolveException(request, response, null, e);
            return;
        }
        chain.doFilter(request, response);
    }

    private void requireActiveMember(UUID userId) {
        Member member = find(userId);
        if (member.isWithdrawn()) {
            throw new BusinessException(ErrorCode.WITHDRAWN);
        }
    }

    private Member find(UUID userId) {
        Optional<Member> optionalMember;
        try {
            optionalMember = memberRepository.findByUserId(userId);
        } catch (BusinessException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new BusinessException(ErrorCode.ACCOUNT_CHECK_UNEXPECTED, e);
        }
        return optionalMember.orElseThrow(() -> new BusinessException(ErrorCode.NOT_MEMBER));
    }

    private static UUID parseUserId(String subject) {
        try {
            return UUID.fromString(subject);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(ErrorCode.LOGIN_EXPIRED, e);
        }
    }
}
