package ur.here.common.exception;

import lombok.Getter;

/**
 * 고양이의 답을 만들지 못했다. 회원의 말에 위기 표현이 있었는지(crisis)를 응답에 함께 붙인다.
 */
@Getter
public class ReplyFailedException extends BusinessException {

    private final boolean crisis;

    public ReplyFailedException(BusinessException cause, boolean crisis) {
        super(cause.getErrorCode(), cause);
        this.crisis = crisis;
    }
}
