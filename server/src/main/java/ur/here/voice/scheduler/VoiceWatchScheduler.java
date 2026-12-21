package ur.here.voice.scheduler;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ur.here.common.scheduling.SerialScheduler;
import ur.here.voice.controller.port.VoiceWatchService;
import ur.here.voice.domain.dto.WatchTargetResult;
import ur.here.voice.service.VoiceWatcher;
import ur.here.voice.service.port.LiveSessionObserver;
import ur.here.common.exception.BusinessException;

/**
 * 안전망: 10초마다 지켜보는 감시자가 없는 열린 통화를 찾아 감시자를 붙인다.
 * (서버가 재시작됐거나, 감시자가 끊는 걸 확인하지 못해 통화가 '끊는 중'으로 남은 경우)
 * 실제 OpenAI에 붙으므로 here.voice-watch.enabled=true일 때만 켠다.
 *
 * <p>이 서버에서 동시에 도는 감시자는 maxWatchers까지만 둔다(메모리 보호). 넘치는 통화는 다음 차례에 맡는다.
 */
@Component
@ConditionalOnProperty(name = "here.voice-watch.enabled", havingValue = "true")
class VoiceWatchScheduler {

    /** 한 번에 맡는 통화 수 */
    static final int CLAIM_LIMIT = 20;
    private static final Logger log = LoggerFactory.getLogger(VoiceWatchScheduler.class);

    private final VoiceWatchService voiceWatchService;
    private final LiveSessionObserver liveSessionObserver;
    private final SerialScheduler.Factory serialSchedulerFactory;
    private final Clock clock;
    private final int maxWatchers;
    private final AtomicInteger runningWatchers = new AtomicInteger();

    VoiceWatchScheduler(VoiceWatchService voiceWatchService, LiveSessionObserver liveSessionObserver, SerialScheduler.Factory serialSchedulerFactory,
            Clock clock, @Value("${here.voice-watch.max-watchers}") int maxWatchers) {
        this.voiceWatchService = voiceWatchService;
        this.liveSessionObserver = liveSessionObserver;
        this.serialSchedulerFactory = serialSchedulerFactory;
        this.clock = clock;
        this.maxWatchers = maxWatchers;
    }

    /** 10초마다 감시자 없는 통화를 맡아 감시자를 띄운다(상한까지만) */
    @Scheduled(fixedDelay = 10_000, initialDelay = 10_000)
    void watchUnattended() {
        int room = maxWatchers - runningWatchers.get();
        if (room <= 0) {
            log.warn("[음성 감시] 동시 감시 한도라 이번 차례 건너뜀 max={}", maxWatchers);
            return;
        }
        int limit = Math.min(CLAIM_LIMIT, room);
        try {
            List<WatchTargetResult> targets = voiceWatchService.claimUnwatched(limit);
            targets.forEach(this::launch);
        } catch (RuntimeException e) {
            log.error("[음성 감시] 시작 실패 cause={}", BusinessException.causeOf(e));
        }
    }

    /** 1시간마다 끝난 통화의 오래된 감시 기록을 지운다 */
    @Scheduled(fixedDelay = 3_600_000, initialDelay = 60_000)
    void deleteOldWatches() {
        try {
            int deleted = voiceWatchService.deleteOldWatches();
            log.info("[음성 감시] 오래된 감시 기록 삭제 count={}", deleted);
        } catch (RuntimeException e) {
            log.error("[음성 감시] 감시 기록 정리 실패 cause={}", BusinessException.causeOf(e));
        }
    }

    /** 지금 이 서버에서 도는 감시자 수(테스트용) */
    int runningWatchers() {
        return runningWatchers.get();
    }

    /** 통화 하나에 감시자를 띄우고, 끝나면 감시자 수를 줄인다 */
    private void launch(WatchTargetResult target) {
        runningWatchers.incrementAndGet();
        SerialScheduler scheduler = serialSchedulerFactory.create();
        VoiceWatcher watcher = new VoiceWatcher(target, voiceWatchService, liveSessionObserver, scheduler, clock,
                runningWatchers::decrementAndGet);
        watcher.start();
    }
}
