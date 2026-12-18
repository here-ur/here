package ur.here.member.scheduler;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ur.here.member.controller.port.MemberService;

/**
 * 탈퇴 정리 일정(예전 DB 크론 here-withdrawal-finalize, here-withdrawn-purge).
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "here.cleanup.enabled", havingValue = "true")
class MemberCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(MemberCleanupScheduler.class);

    private final MemberService memberService;

    /** 매시 7분: 탈퇴 신청 7일이 지난 계정의 로그인을 막는다 */
    @Scheduled(cron = "0 7 * * * *", zone = "Asia/Seoul")
    void finalizeWithdrawals() {
        try {
            int banned = memberService.finalizeWithdrawals();
            log.info("withdrawals finalized: {}", banned);
        } catch (RuntimeException e) {
            log.error("withdrawal finalize failed ({})", e.getClass().getSimpleName());
        }
    }

    /** 매일 03:50(한국): 보관 기간이 끝난 탈퇴 계정을 지운다. 04:00 DB 백업 전에 끝나게 */
    @Scheduled(cron = "0 50 3 * * *", zone = "Asia/Seoul")
    void deleteExpiredWithdrawnMembers() {
        try {
            int deleted = memberService.deleteExpiredWithdrawnMembers();
            log.info("withdrawn members deleted: {}", deleted);
        } catch (RuntimeException e) {
            log.error("withdrawn member purge failed ({})", e.getClass().getSimpleName());
        }
    }
}
