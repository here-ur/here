package ur.here.chat.controller.response;

import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * POST /api/live/context 응답. 기억 내용이 있어 toString을 만들지 않는다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class LiveContextResponse {

    /** 앱이 이 모양 그대로 음성 모델에 넘긴다 */
    private final Map<String, Object> context;

    public static LiveContextResponse of(Map<String, Object> turnContext) {
        return new LiveContextResponse(turnContext);
    }
}
