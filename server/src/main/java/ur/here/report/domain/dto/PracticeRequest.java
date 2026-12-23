package ur.here.report.domain.dto;

import java.time.LocalDate;
import java.util.Set;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

/**
 * 앱이 저장해 달라고 보낸 연습 기록 하나.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class PracticeRequest {

    /** DB 제약(practice_events)과 같은 목록 */
    private static final Set<String> PRACTICE_IDS =
            Set.of("breath", "good-line", "water", "shoulders", "window", "thanks", "one-thing", "walk");
    private static final Set<String> ACTIONS = Set.of("done", "later", "closed");

    private final LocalDate day;
    private final String practiceId;
    private final String action;

    public static PracticeRequest of(LocalDate day, String practiceId, String action) {
        if (!PRACTICE_IDS.contains(practiceId) || !ACTIONS.contains(action)) {
            throw new BusinessException(ErrorCode.INVALID_ACTIVITY);
        }
        return new PracticeRequest(day, practiceId, action);
    }
}
