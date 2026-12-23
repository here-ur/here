package ur.here.chat.controller.response;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.voice.domain.dto.LiveSessionResult;
import ur.here.voice.domain.dto.StartedCallResult;

/** 연결된 통화. 지시문과 세션 설정은 내보내지 않는다 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class LiveStartResponse {

    private final String id;
    private final String sdp;
    /** 앱이 보낸 글자 그대로 */
    private final String callId;
    /** epoch 초 */
    private final long deadlineAt;
    /** 시작이 확인되기 전이라 deadlineAt은 임시 마감이다. 앱은 /api/live/status로 확정된 마감을 받는다 */
    private final boolean awaitingStart;
    private final String model;
    private final String voice;
    private final boolean memory;

    public static LiveStartResponse of(String callId, StartedCallResult startedCall, boolean memoryEnabled) {
        LiveSessionResult session = startedCall.getSession();
        long deadlineSeconds = startedCall.getDeadlineAt().getEpochSecond();
        return new LiveStartResponse(session.getSessionId(), session.getSdpAnswer(), callId, deadlineSeconds, true,
                session.getModel(), session.getVoice(), memoryEnabled);
    }
}
