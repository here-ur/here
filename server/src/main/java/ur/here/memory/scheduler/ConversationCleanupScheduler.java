package ur.here.memory.scheduler;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ur.here.memory.controller.port.ConversationService;
import ur.here.common.exception.BusinessException;

/**
 * 대화 원문 정리 일정(예전 DB 크론 here-conversation-retention).
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "here.cleanup.enabled", havingValue = "true")
class ConversationCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(ConversationCleanupScheduler.class);

    private final ConversationService conversationService;

    /** 10분마다: 보관 기간이 끝난 대화 원문을 지운다 */
    @Scheduled(cron = "0 */10 * * * *", zone = "Asia/Seoul")
    void deleteExpiredMessages() {
        try {
            int deleted = conversationService.deleteExpiredMessages();
            log.info("[대화 원문 정리] 삭제 count={}", deleted);
        } catch (RuntimeException e) {
            log.error("[대화 원문 정리] 실패 cause={}", BusinessException.causeOf(e));
        }
    }
}
