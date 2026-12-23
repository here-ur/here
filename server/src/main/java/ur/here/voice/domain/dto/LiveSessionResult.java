package ur.here.voice.domain.dto;

import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * OpenAI가 만든 음성 통화. 받은 값을 그대로 담고, 쓸 수 있는 값인지는 메서드로 확인한다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class LiveSessionResult {

    private static final Pattern SESSION_ID = Pattern.compile("[a-zA-Z0-9_-]{1,200}");
    private static final String SDP_START = "v=0";

    private final String sessionId;
    private final String sdpAnswer;
    private final String model;
    private final String voice;

    public static LiveSessionResult of(String sessionId, String sdpAnswer, String model, String voice) {
        return new LiveSessionResult(sessionId, sdpAnswer, model, voice);
    }

    public boolean hasValidId() {
        return SESSION_ID.matcher(sessionId).matches();
    }

    public boolean hasValidAnswer() {
        return sdpAnswer.startsWith(SDP_START);
    }
}
