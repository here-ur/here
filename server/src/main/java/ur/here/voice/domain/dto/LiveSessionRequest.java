package ur.here.voice.domain.dto;

import java.util.Optional;
import lombok.Builder;
import lombok.Getter;

/**
 * OpenAI에 새 음성 통화를 요청할 내용. 지시문에 대화 내용이 들어 있어 toString을 두지 않는다.
 */
@Getter
@Builder
public final class LiveSessionRequest {

    /** 통화 내내 지킬 지시문 */
    private final String instructions;
    /** 연결되자마자 먼저 인사하게 하는 지시 */
    private final String openingText;
    /** 브라우저가 만든 WebRTC 연결 제안 */
    private final String sdpOffer;
    /** 브라우저가 이벤트를 주고받을 데이터 채널 번호 */
    private final Optional<Integer> dataChannelId;
}
