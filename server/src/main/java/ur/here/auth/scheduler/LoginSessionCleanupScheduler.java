package ur.here.auth.scheduler;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ur.here.auth.controller.port.LoginSessionService;
import ur.here.common.exception.BusinessException;

/**
 * 끝난 로그인 세션 정리 일정.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "here.cleanup.enabled", havingValue = "true")
class LoginSessionCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(LoginSessionCleanupScheduler.class);

    private final LoginSessionService loginSessionService;

    /** 매일 03:30(한국): 만료됐거나 끊긴 세션을 지운다 */
    @Scheduled(cron = "0 30 3 * * *", zone = "Asia/Seoul")
    void deleteEndedSessions() {
        try {
            int deleted = loginSessionService.deleteEndedSessions();
            log.info("[로그인 세션 정리] 삭제 count={}", deleted);
        } catch (RuntimeException e) {
            log.error("[로그인 세션 정리] 실패 cause={}", BusinessException.causeOf(e));
        }
    }
}
