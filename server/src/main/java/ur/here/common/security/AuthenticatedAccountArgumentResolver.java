package ur.here.common.security;

import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * 컨트롤러 매개변수 AuthenticatedAccount를 채운다. 값은 MemberGateFilter가 토큰에서 읽어 넣어 둔 것이다.
 */
final class AuthenticatedAccountArgumentResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType().equals(AuthenticatedAccount.class);
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mav, NativeWebRequest request,
            WebDataBinderFactory binderFactory) {
        Object account = request.getAttribute(MemberGateFilter.ACCOUNT_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        if (account == null) {
            // 회원 확인을 건너뛰지 않는 경로에서 계정을 요구한 경우. 코드 실수라 바로 드러나게 한다.
            throw new IllegalStateException("AuthenticatedAccount is not available on this route");
        }
        return account;
    }
}
