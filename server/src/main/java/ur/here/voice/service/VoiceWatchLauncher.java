package ur.here.voice.service;

import java.time.Clock;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import ur.here.common.scheduling.SerialScheduler;
import ur.here.voice.controller.port.VoiceWatchService;
import ur.here.voice.domain.dto.WatchTargetResult;
import ur.here.voice.service.port.LiveSessionObserver;

/**
 * 통화에 감시자를 띄운다. 이 서버에서 동시에 도는 감시자는 maxWatchers(VoiceWatchProperties)까지만 둔다(메모리 보호).
 * 통화 시작 API와 안전망(VoiceWatchScheduler)이 같은 상한을 함께 쓴다.
 */
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(VoiceWatchProperties.class)
public class VoiceWatchLauncher {

    private final VoiceWatchService voiceWatchService;
    private final LiveSessionObserver liveSessionObserver;
    private final SerialScheduler.Factory serialSchedulerFactory;
    private final Clock clock;
    private final VoiceWatchProperties voiceWatchProperties;
    private final AtomicInteger runningWatchers = new AtomicInteger();

    /** 더 띄울 수 있는 감시자 수 */
    public int room() {
        return voiceWatchProperties.getMaxWatchers() - runningWatchers.get();
    }

    /** 지금 이 서버에서 도는 감시자 수 */
    public int runningWatchers() {
        return runningWatchers.get();
    }

    /** 통화 하나에 감시자를 띄우고, 끝나면 감시자 수를 줄인다 */
    public void launch(WatchTargetResult target) {
        runningWatchers.incrementAndGet();
        SerialScheduler scheduler = serialSchedulerFactory.create();
        VoiceWatcher watcher = new VoiceWatcher(target, voiceWatchService, liveSessionObserver, scheduler, clock,
                runningWatchers::decrementAndGet);
        watcher.start();
    }
}
