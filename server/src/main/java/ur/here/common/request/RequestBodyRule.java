package ur.here.common.request;

import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import ur.here.common.exception.ErrorCode;

/** @RequestBody로 받는 클래스의 크기 제한과 실패 문구. 붙이지 않으면 기본값을 쓴다 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
public @interface RequestBodyRule {

    int maxBytes() default 16 * 1024;

    int timeoutSeconds() default 5;

    /** JSON이라고 밝히지 않았다 */
    ErrorCode notJson() default ErrorCode.JSON_REQUIRED;

    ErrorCode tooLarge() default ErrorCode.BODY_TOO_LARGE;

    ErrorCode timeout() default ErrorCode.BODY_TIMEOUT;

    /** 비었거나 깨진 JSON */
    ErrorCode unreadable() default ErrorCode.INVALID_BODY;

    /** JSON이지만 값의 형식이 다르다 */
    ErrorCode invalid() default ErrorCode.BAD_REQUEST;

    /** 실패 응답에 위기 여부(crisis)를 붙이는 API인지 */
    boolean withCrisis() default false;
}
