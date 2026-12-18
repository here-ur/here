package ur.here.report.infrastructure;

import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.report.infrastructure.jpa.ActivityDayJpaRepository;
import ur.here.report.service.port.ActivityRepository;

/**
 * 활동 기록 저장소 구현.
 */
@Component
@RequiredArgsConstructor
class ActivityRepositoryImpl implements ActivityRepository {

    private final ActivityDayJpaRepository activityDayJpaRepository;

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
}
