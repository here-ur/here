package ur.here.voice.service.port;

import ur.here.voice.domain.dto.LiveSessionRequest;
import ur.here.voice.domain.dto.LiveSessionResult;

/** OpenAI에 새 음성 통화를 만든다 */
public interface LiveSessionClient {

    /** OpenAI 키가 있는지 */
    boolean isConfigured();

    /**
     * 통화를 만든다. 비용이 드는 요청이라 재시도하지 않는다.
     *
     * @throws LiveSessionRefusedException OpenAI가 실패 상태 코드로 답했을 때
     */
    LiveSessionResult create(LiveSessionRequest request);
}
