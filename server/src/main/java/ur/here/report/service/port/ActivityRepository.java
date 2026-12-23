package ur.here.report.service.port;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import ur.here.report.domain.ActivityChoice;
import ur.here.report.domain.ActivityDay;
import ur.here.report.domain.PracticeEvent;

/**
 * 활동 기록 저장소 포트.
 */
public interface ActivityRepository {

    /** day보다 앞선 날의 하루 활동 기록을 지운다. 지운 수를 돌려준다 */
    int deleteDaysBefore(LocalDate day);

    /** day보다 앞선 날의 활동 선택을 지운다. keptKind 종류는 남긴다. 지운 수를 돌려준다 */
    int deleteChoicesBefore(LocalDate day, String keptKind);

    /** day보다 앞선 날의 연습 기록을 지운다. 지운 수를 돌려준다 */
    int deletePracticeEventsBefore(LocalDate day);

    /** 회원의 하루 활동 기록, 활동 선택, 연습 기록을 모두 지운다 */
    void deleteAllOf(UUID userId);

    /** 회원 단위 락(트랜잭션 종료 시 해제). 같은 회원의 저장과 삭제가 동시에 실행되지 않게 한다 */
    void lockMember(UUID userId);

    /** firstDay(포함)부터의 하루 활동 기록, 날짜순 */
    List<ActivityDay> findDaysFrom(UUID userId, LocalDate firstDay);

    /** firstDay(포함)부터의 활동 선택, 날짜순. settingKind 종류는 날짜와 상관없이 포함한다 */
    List<ActivityChoice> findChoicesFrom(UUID userId, LocalDate firstDay, String settingKind);

    /** firstDay(포함)부터의 연습 기록, 날짜순 */
    List<PracticeEvent> findPracticeEventsFrom(UUID userId, LocalDate firstDay);

    void saveDays(List<ActivityDay> activityDays);

    void saveChoices(List<ActivityChoice> activityChoices);

    void savePracticeEvents(List<PracticeEvent> practiceEvents);
}
