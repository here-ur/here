package ur.here.report.service.port;

import java.time.LocalDate;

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
}
