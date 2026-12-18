package ur.here.report.scheduler;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ur.here.report.controller.port.ActivityService;

/**
 * 활동 기록 정리 일정(예전 DB 크론 here-activity-retention).
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "here.cleanup.enabled", havingValue = "true")
class ActivityCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(ActivityCleanupScheduler.class);

    private final ActivityService activityService;

    /** 매일 03:15(한국): 보관 기간이 끝난 활동 기록을 지운다 */
    @Scheduled(cron = "0 15 3 * * *", zone = "Asia/Seoul")
    void deleteExpiredActivity() {
        try {
            int deleted = activityService.deleteExpiredActivity();
            log.info("expired activity days deleted: {}", deleted);
        } catch (RuntimeException e) {
            log.error("activity cleanup failed ({})", e.getClass().getSimpleName());
        }
    }
}
