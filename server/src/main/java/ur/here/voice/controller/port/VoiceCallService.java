package ur.here.voice.controller.port;

import java.util.UUID;
import ur.here.voice.domain.dto.CallStatusResult;
import ur.here.voice.domain.dto.VoiceQuotaResult;

/**
 * 회원이 보는 음성 통화 정보(통화 상태, 남은 음성 시간)와 통화 종료 요청.
 */
public interface VoiceCallService {

    /** 내 통화의 상태. 남의 통화는 없는 통화로 답한다 */
    CallStatusResult findCallStatus(UUID userId, UUID callId);

    /** 지금 이야기 중인 내 통화인지 확인한다. 끝났거나 남의 통화면 VOICE_CALL_ENDED */
    void requireTalkingCall(UUID userId, UUID callId);

    /** 내 통화를 끊어 달라고 요청한다. 아직 끝나지 않은 내 통화가 있었는지 돌려준다 */
    boolean requestClose(UUID userId, UUID callId);

    /** 오늘·이번 달에 쓴 음성 시간과 한도 */
    VoiceQuotaResult findQuota(UUID userId);
}
