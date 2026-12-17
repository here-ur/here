package ur.here.common.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

/**
 * Spring Security의 인증 실패를 ErrorCode로 바꿔 GlobalExceptionHandler로 넘긴다(응답은 거기서만 만든다).
 * - 토큰 없음·형식 틀림 → LOGIN_REQUIRED
 * - 서명·만료·발급자·대상이 틀린 토큰 → LOGIN_EXPIRED
 * - 공개 키를 받아 오지 못함(발급자 쪽 장애) → LOGIN_UNAVAILABLE
 */
@RequiredArgsConstructor
final class AuthFailureHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final HandlerExceptionResolver handlerExceptionResolver;

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e) {
        ErrorCode code;
        if (e instanceof InsufficientAuthenticationException) {
            code = ErrorCode.LOGIN_REQUIRED;
        } else if (e instanceof AuthenticationServiceException) {
            code = ErrorCode.LOGIN_UNAVAILABLE; // 토큰 문제가 아니라 확인하는 쪽 문제라 다시 로그인시키지 않는다
        } else {
            code = ErrorCode.LOGIN_EXPIRED;
        }
        handlerExceptionResolver.resolveException(request, response, null, new BusinessException(code, e));
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException e) {
        handlerExceptionResolver.resolveException(request, response, null, new BusinessException(ErrorCode.FORBIDDEN, e));
    }
}
