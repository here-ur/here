package ur.here.common.exception;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;

/**
 * 모든 API의 실패 응답 본문. 지금 Next API와 같은 {"error": "..."} 모양을 지킨다.
 * 앱이 실패 종류를 구분해야 하는 몇 가지에만 code가 붙는다. 문구는 사용자에게 보이는 한국어이며, 내부 정보(스택·쿼리·경로)를 담지 않는다.
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ErrorResponse {

    private final String error;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private final String code;
    /** 앱이 예전 버전을 보고 있을 때만: 지금 버전 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private final String version;

    public static ErrorResponse of(ErrorCode errorCode) {
        return new ErrorResponse(errorCode.getMessage(), errorCode.getClientCode(), null);
    }

    public static ErrorResponse of(ErrorCode errorCode, String currentVersion) {
        return new ErrorResponse(errorCode.getMessage(), errorCode.getClientCode(), currentVersion);
    }
}
