package ur.here.memory.scheduler;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ur.here.memory.service.ConversationSummaryWorker;
import ur.here.common.exception.BusinessException;

/**
 * 대화 요약 일정(예전 DB 크론 here-conversation-memory-worker, 5분마다).
 * 유료 AI를 부르므로 here.memory-worker.enabled=true일 때만 켠다(기본 꺼짐, 운영 전환 때 켬).
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "here.memory-worker.enabled", havingValue = "true")
class ConversationSummaryScheduler {

    private static final Logger log = LoggerFactory.getLogger(ConversationSummaryScheduler.class);

    private final ConversationSummaryWorker conversationSummaryWorker;

    /** 5분마다: 차례인 대화 묶음을 요약한다 */
    @Scheduled(cron = "0 */5 * * * *", zone = "Asia/Seoul")
    void summarize() {
        try {
            conversationSummaryWorker.run();
        } catch (RuntimeException e) {
            log.error("[대화 요약] 실행 오류 cause={}", BusinessException.causeOf(e));
        }
    }
}
