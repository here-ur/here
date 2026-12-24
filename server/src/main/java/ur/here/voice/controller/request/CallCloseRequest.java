package ur.here.voice.controller.request;

import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.request.RequestBodyRule;
import ur.here.common.request.UuidText;

/** 통화 종료 요청. 본문을 읽지 못해도 앱에는 종료 실패로 알린다(앱이 다시 요청하게) */
@Getter
@NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
@RequestBodyRule(maxBytes = 1024, timeoutSeconds = 3,
        notJson = ErrorCode.VOICE_CLOSE_UNAVAILABLE, tooLarge = ErrorCode.VOICE_CLOSE_UNAVAILABLE,
        timeout = ErrorCode.VOICE_CLOSE_UNAVAILABLE, unreadable = ErrorCode.VOICE_CLOSE_UNAVAILABLE,
        invalid = ErrorCode.VOICE_CLOSE_UNAVAILABLE)
public class CallCloseRequest {

    private String callId;

    public UUID toCallId() {
        return UuidText.find(callId).orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CALL));
    }
}
