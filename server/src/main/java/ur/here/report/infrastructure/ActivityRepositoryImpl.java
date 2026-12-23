package ur.here.report.infrastructure;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.report.domain.ActivityChoice;
import ur.here.report.domain.ActivityDay;
import ur.here.report.domain.PracticeEvent;
import ur.here.report.infrastructure.jpa.ActivityChoiceJpaRepository;
import ur.here.report.infrastructure.jpa.ActivityDayJpaRepository;
import ur.here.report.infrastructure.jpa.PracticeEventJpaRepository;
import ur.here.report.service.port.ActivityRepository;

/**
 * 활동 기록 저장소 구현.
 */
@Component
@RequiredArgsConstructor
class ActivityRepositoryImpl implements ActivityRepository {

    private final ActivityDayJpaRepository activityDayJpaRepository;
    private final ActivityChoiceJpaRepository activityChoiceJpaRepository;
    private final PracticeEventJpaRepository practiceEventJpaRepository;

    /** day보다 앞선 날의 하루 활동 기록을 지운다 */
    @Override
    public int deleteDaysBefore(LocalDate day) {
        return activityDayJpaRepository.deleteDaysBefore(day);
    }

    /** day보다 앞선 날의 활동 선택을 지운다(keptKind는 남김) */
    @Override
    public int deleteChoicesBefore(LocalDate day, String keptKind) {
        return activityDayJpaRepository.deleteChoicesBefore(day, keptKind);
    }

    /** day보다 앞선 날의 연습 기록을 지운다 */
    @Override
    public int deletePracticeEventsBefore(LocalDate day) {
        return activityDayJpaRepository.deletePracticeEventsBefore(day);
    }

    /** 회원의 활동 기록 전체 삭제 */
    @Override
    public void deleteAllOf(UUID userId) {
        activityDayJpaRepository.deleteDaysOf(userId);
        activityDayJpaRepository.deleteChoicesOf(userId);
        activityDayJpaRepository.deletePracticeEventsOf(userId);
    }

    @Override
    public void lockMember(UUID userId) {
        activityDayJpaRepository.lockMember(userId);
    }

    @Override
    public List<ActivityDay> findDaysFrom(UUID userId, LocalDate firstDay) {
        return activityDayJpaRepository.findByUserIdAndDayGreaterThanEqualOrderByDay(userId, firstDay);
    }

    @Override
    public List<ActivityChoice> findChoicesFrom(UUID userId, LocalDate firstDay, String settingKind) {
        return activityChoiceJpaRepository.findChoicesFrom(userId, firstDay, settingKind);
    }

    @Override
    public List<PracticeEvent> findPracticeEventsFrom(UUID userId, LocalDate firstDay) {
        return practiceEventJpaRepository.findByUserIdAndDayGreaterThanEqualOrderByDay(userId, firstDay);
    }

    @Override
    public void saveDays(List<ActivityDay> activityDays) {
        activityDayJpaRepository.saveAll(activityDays);
    }

    @Override
    public void saveChoices(List<ActivityChoice> activityChoices) {
        activityChoiceJpaRepository.saveAll(activityChoices);
    }

    @Override
    public void savePracticeEvents(List<PracticeEvent> practiceEvents) {
        practiceEventJpaRepository.saveAll(practiceEvents);
    }
}
