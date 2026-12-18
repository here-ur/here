package ur.here.report.service;

import java.time.Clock;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.report.controller.port.ActivityService;
import ur.here.report.domain.ActivityDay;
import ur.here.report.service.port.ActivityRepository;

/**
 * 활동 기록 정리. 보관 기간은 ActivityDay에 있다(예전 DB 함수 purge_expired_activity와 같은 규칙).
 */
@Service
@RequiredArgsConstructor
public class ActivityServiceImpl implements ActivityService {

    private final ActivityRepository activityRepository;
    private final Clock clock;

    /** 하루 활동 기록, 활동 선택(표정 고르기 허락 설정은 제외), 연습 기록을 같은 날짜 기준으로 지운다 */
    @Override
    @Transactional
    public int deleteExpiredActivity() {
        LocalDate expiredBefore = ActivityDay.expiredBefore(clock.instant());
        int deletedDays = activityRepository.deleteDaysBefore(expiredBefore);
        activityRepository.deleteChoicesBefore(expiredBefore, ActivityDay.MOOD_CONSENT_CHOICE_KIND);
        activityRepository.deletePracticeEventsBefore(expiredBefore);
        return deletedDays;
    }
}
