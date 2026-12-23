package ur.here.common.exception;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 답을 만드는 API의 실패 응답 본문. 답하지 못했어도 crisis가 true면 앱이 109를 띄운다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ReplyErrorResponse {

    private final String error;
    private final boolean crisis;
    /** 도움받기 안내. 지금은 쓰지 않아 항상 false */
    private final boolean suggest;

    static ReplyErrorResponse of(ErrorCode errorCode, boolean crisis) {
        return new ReplyErrorResponse(errorCode.getMessage(), crisis, false);
    }
}
