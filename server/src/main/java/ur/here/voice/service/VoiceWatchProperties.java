package ur.here.voice.service;

import java.time.Duration;
import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 음성 감시 설정(here.voice-watch). attachWait는 yml에 두지 않는 코드 기본값이다(통화 시작의 다른 시간 값과 맞물림).
 */
@Getter
@ConfigurationProperties("here.voice-watch")
public class VoiceWatchProperties {

    /** 꺼져 있으면 통화를 끊어 줄 감시자가 없으므로 통화도 만들지 않는다 */
    private final boolean enabled;
    /** 이 서버에서 동시에 도는 감시자 최대 수(메모리 보호) */
    private final int maxWatchers;
    /** 통화를 만든 뒤 감시자가 붙기를 기다리는 시간. 준비 마감(20초)보다 짧아야 한다 */
    private final Duration attachWait;

    public VoiceWatchProperties(boolean enabled, int maxWatchers, @DefaultValue("8s") Duration attachWait) {
        this.enabled = enabled;
        this.maxWatchers = maxWatchers;
        this.attachWait = attachWait;
    }
}
