ㄷpackage ur.here.global.security;

import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * 컨트롤러 매개변수 AuthenticatedMember를 채운다. 값은 MemberGateFilter가 확인을 마친 뒤 넣어 둔 것이다.
 */
final class AuthenticatedMemberArgumentResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType().equals(AuthenticatedMember.class);
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mav, NativeWebRequest request,
            WebDataBinderFactory binderFactory) {
        Object member = request.getAttribute(MemberGateFilter.ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        if (member == null) {
            // 보안 설정이 이 경로를 로그인 없이 열어 둔 상태에서 회원을 요구한 경우. 코드 실수라 바로 드러나게 한다.
            throw new IllegalStateException("AuthenticatedMember is not available on this route");
        }
        return member;
    }
}
