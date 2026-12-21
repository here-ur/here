package ur.here.common.exception;

import lombok.Getter;

/**
 * 모든 실패는 이 예외 하나로 던진다. 응답은 GlobalExceptionHandler가 ErrorCode대로 만든다.
 * 예외 메시지는 로그용(오류 코드 이름)이고, 사용자 문구는 ErrorCode에만 있다.
 */
@Getter
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.name());
        this.errorCode = errorCode;
    }

    public BusinessException(ErrorCode errorCode, Throwable cause) {
        super(errorCode.name(), cause);
        this.errorCode = errorCode;
    }

    /** 로그에 남길 원인: 우리 예외면 오류 코드, 아니면 예외 종류(메시지에는 회원 ID 같은 값이 섞일 수 있어 남기지 않음) */
    public static String causeOf(Throwable e) {
        if (e instanceof BusinessException business) {
            return business.getErrorCode().name();
        }
        return e.getClass().getSimpleName();
    }
}
