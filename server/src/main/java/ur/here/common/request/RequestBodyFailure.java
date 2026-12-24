package ur.here.common.request;

import java.io.IOException;
import org.springframework.core.MethodParameter;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.method.HandlerMethod;
import tools.jackson.core.exc.StreamReadException;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.exception.ReplyFailedException;

/** 본문을 받지 못한 실패를 그 API의 문구(RequestBodyRule)로 바꾼다 */
public final class RequestBodyFailure {

    private RequestBodyFailure() {
    }

    public static BusinessException unreadable(HandlerMethod handlerMethod, HttpMessageNotReadableException e) {
        RequestBodyRule rule = ruleOf(handlerMethod);
        Throwable cause = e.getCause();
        if (cause instanceof IOException) {
            // 본문이 오다 멈췄거나 앱이 연결을 끊었다
            return of(rule, rule.timeout(), e);
        }
        if (cause instanceof StreamReadException) {
            return of(rule, rule.unreadable(), e);
        }
        return of(rule, rule.invalid(), e);
    }

    public static BusinessException invalid(HandlerMethod handlerMethod, Exception e) {
        RequestBodyRule rule = ruleOf(handlerMethod);
        return of(rule, rule.invalid(), e);
    }

    public static BusinessException notJson(HandlerMethod handlerMethod, Exception e) {
        RequestBodyRule rule = ruleOf(handlerMethod);
        return of(rule, rule.notJson(), e);
    }

    static BusinessException of(RequestBodyRule rule, ErrorCode errorCode, Throwable cause) {
        BusinessException failure = new BusinessException(errorCode, cause);
        return rule.withCrisis() ? new ReplyFailedException(failure, false) : failure;
    }

    static RequestBodyRule ruleOf(MethodParameter parameter) {
        RequestBodyRule rule = parameter.getParameterType().getAnnotation(RequestBodyRule.class);
        return rule != null ? rule : DefaultRule.class.getAnnotation(RequestBodyRule.class);
    }

    private static RequestBodyRule ruleOf(HandlerMethod handlerMethod) {
        for (MethodParameter parameter : handlerMethod.getMethodParameters()) {
            if (parameter.hasParameterAnnotation(RequestBody.class)) {
                return ruleOf(parameter);
            }
        }
        return DefaultRule.class.getAnnotation(RequestBodyRule.class);
    }

    @RequestBodyRule
    private static final class DefaultRule {
    }
}
