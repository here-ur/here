package ur.here.voice.controller.port;

import java.util.UUID;
import ur.here.voice.domain.dto.CallStatusResult;
import ur.here.voice.domain.dto.VoiceQuotaResult;

/**
 * 회원이 보는 음성 통화 정보(통화 상태, 남은 음성 시간). 지금은 조회만 있다.
 */
public interface VoiceCallService {

    /** 내 통화의 상태. 남의 통화는 없는 통화로 답한다 */
    CallStatusResult findCallStatus(UUID userId, UUID callId);

    /** 오늘·이번 달에 쓴 음성 시간과 한도 */
    VoiceQuotaResult findQuota(UUID userId);
}
