package ur.here.common.exception;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;

/**
 * 모든 API의 실패 응답 본문. 지금 Next API와 같은 {"error": "..."} 모양을 지킨다.
 * 문구는 사용자에게 보이는 한국어이며, 내부 정보(스택·쿼리·경로)를 담지 않는다.
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ErrorResponse {

    private final String error;

    public static ErrorResponse of(String message) {
        return new ErrorResponse(message);
    }
}
