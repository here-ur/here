package ur.here.voice.controller.response;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;

/**
 * 통화 종료 요청 응답. requested가 false면 끝낼 통화가 없었다.
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class CloseRequestResponse {

    private final boolean requested;

    public static CloseRequestResponse of(boolean requested) {
        return new CloseRequestResponse(requested);
    }
}
