package ur.here.voice.controller.port;

import java.util.UUID;
import ur.here.voice.domain.dto.LiveSessionRequest;
import ur.here.voice.domain.dto.StartedCallResult;

/** 음성 통화 시작 */
public interface VoiceCallStartService {

    /** 한도를 확인하고 OpenAI 통화를 만든 뒤, 감시자가 붙은 것까지 확인하고 돌려준다 */
    StartedCallResult start(UUID userId, UUID callId, LiveSessionRequest sessionRequest);
}
