package ur.here.voice.service.port;

import lombok.Getter;
import ur.here.voice.domain.enums.LiveRefusalReason;

/**
 * OpenAI가 실패 상태 코드로 답했다. OpenAI의 문구에는 계정 정보가 섞일 수 있어 담지 않는다.
 */
@Getter
public class LiveSessionRefusedException extends RuntimeException {

    private static final int TOO_MANY_REQUESTS = 429;

    private final int status;
    private final LiveRefusalReason reason;

    public LiveSessionRefusedException(int status, LiveRefusalReason reason) {
        super("live session refused status=" + status + " reason=" + reason);
        this.status = status;
        this.reason = reason;
    }

    public boolean isTooManyRequests() {
        return status == TOO_MANY_REQUESTS;
    }

    /** 요청이 거절돼 통화가 만들어지지 않은 것이 확실한지. 5xx는 만들어졌는지 알 수 없다 */
    public boolean isCertainlyNotCreated() {
        return status >= 400 && status < 500;
    }
}
