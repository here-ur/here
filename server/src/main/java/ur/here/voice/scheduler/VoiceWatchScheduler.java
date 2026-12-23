package ur.here.voice.scheduler;

import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ur.here.voice.controller.port.VoiceWatchService;
import ur.here.voice.service.VoiceWatchLauncher;
import ur.here.voice.domain.dto.WatchTargetResult;
import ur.here.common.exception.BusinessException;

/**
 * 안전망: 10초마다 지켜보는 감시자가 없는 열린 통화를 찾아 감시자를 붙인다.
 * (서버가 재시작됐거나, 감시자가 끊는 걸 확인하지 못해 통화가 '끊는 중'으로 남은 경우)
 * 실제 OpenAI에 붙으므로 here.voice-watch.enabled=true일 때만 켠다.
 *
 * <p>동시에 도는 감시자가 상한(VoiceWatchLauncher)에 닿으면 넘치는 통화는 다음 실행 때 선점한다.
 */
@Slf4j
@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "here.voice-watch.enabled", havingValue = "true")
class VoiceWatchScheduler {

    /** 한 번에 선점하는 통화 수 */
    static final int CLAIM_LIMIT = 20;

    private final VoiceWatchService voiceWatchService;
    private final VoiceWatchLauncher voiceWatchLauncher;

    /** 10초마다 감시자 없는 통화를 선점해 감시자를 띄운다(상한까지만) */
    @Scheduled(fixedDelay = 10_000, initialDelay = 10_000)
    void watchUnattended() {
        int room = voiceWatchLauncher.room();
        if (room <= 0) {
            log.warn("[음성 감시] 동시 감시 한도라 이번 차례 건너뜀");
            return;
        }
        int limit = Math.min(CLAIM_LIMIT, room);
        try {
            List<WatchTargetResult> targets = voiceWatchService.claimUnwatched(limit);
            targets.forEach(voiceWatchLauncher::launch);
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
}
