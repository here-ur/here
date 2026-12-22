package ur.here.memory.scheduler;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ur.here.common.exception.BusinessException;
import ur.here.memory.service.MemoryOrganizeWorker;

/**
 * 기억 정리 cron 작업(매일 새벽 3:00~5:55, 5분마다). 예전 DB 크론 here-context-maintenance와 같은 시각이다.
 * 유료 AI를 부르므로 here.memory-worker.enabled=true일 때만 켠다(기본 꺼짐, 운영 전환 때 켬).
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "here.memory-worker.enabled", havingValue = "true")
class MemoryOrganizeScheduler {

    private static final Logger log = LoggerFactory.getLogger(MemoryOrganizeScheduler.class);

    private final MemoryOrganizeWorker memoryOrganizeWorker;

    /** 한국 새벽 3:00~5:55, 5분마다: 정리할 회원의 기억을 합치고 대화 요약을 다시 쓴다 */
    @Scheduled(cron = "0 */5 3-5 * * *", zone = "Asia/Seoul")
    void maintain() {
        try {
            memoryOrganizeWorker.run();
        } catch (RuntimeException e) {
            log.error("[기억 정리] 실행 오류 cause={}", BusinessException.causeOf(e));
        }
    }
}
