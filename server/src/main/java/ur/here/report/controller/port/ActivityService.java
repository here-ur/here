package ur.here.report.controller.port;

import java.util.UUID;

/**
 * 리포트 활동 기록 지우기(보관 기간 정리, 동의 철회).
 */
public interface ActivityService {

    /** 보관 기간(한국 날짜 365일)이 끝난 활동 기록을 지운다. 표정 고르기 허락 설정은 남긴다. 지운 하루 기록 수를 돌려준다 */
    int deleteExpiredActivity();

    /** 회원의 활동 기록을 모두 지운다(동의 철회) */
    void deleteActivity(UUID userId);
}
