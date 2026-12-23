package ur.here.common.exception;

import lombok.Getter;

/**
 * 잠시 뒤 다시 부르면 되는 실패. 응답에 Retry-After 헤더(초)가 붙는다.
 */
@Getter
public class RetryLaterException extends BusinessException {

    private final long retryAfterSeconds;

    public RetryLaterException(ErrorCode errorCode, long retryAfterSeconds) {
        super(errorCode);
        this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }
}
