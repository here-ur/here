package ur.here.chat.controller.request;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.domain.dto.PendingTurnRequest;

/** 통화에서 방금 했지만 아직 저장되지 않은 말. content는 원문이라 toString을 만들지 않는다 */
@Getter
@NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
class PendingTurn {

    private static final int MAX_TURNS = 16;
    private static final int MAX_TURN_CHARS = 8000;
    private static final int MAX_TOTAL_CHARS = 24_000;
    /** 대화 원문을 보관하는 기간 */
    private static final Duration KEPT = Duration.ofDays(30);
    /** 기기 시계가 조금 빠른 것은 봐준다 */
    private static final Duration CLOCK_SKEW = Duration.ofMinutes(5);
    // UUID.compareTo는 부호가 있는 수로 비교해 글자 순서와 다르다
    private static final Comparator<PendingTurnRequest> SPOKEN_ORDER = Comparator
            .comparing(PendingTurnRequest::getSpokenAt)
            .thenComparing(turn -> turn.getId().toString());

    private UUID id;
    private String content;
    /** 앱에서 말한 시각(ms) */
    private Long at;

    /** 말한 순서로 돌려준다. 보관 기간이 지났거나 미래의 말은 뺀다. 보내지 않았으면 빈 목록 */
    static List<PendingTurnRequest> toRequests(List<PendingTurn> pendingTurns, Instant now) {
        if (pendingTurns == null) {
            return List.of();
        }
        if (pendingTurns.size() > MAX_TURNS) {
            throw invalid();
        }
        List<PendingTurnRequest> turnRequests = new ArrayList<>();
        Set<UUID> ids = new HashSet<>();
        int totalChars = 0;
        for (PendingTurn pendingTurn : pendingTurns) {
            if (pendingTurn == null || !pendingTurn.isAllowed()) {
                throw invalid();
            }
            totalChars += pendingTurn.content.length();
            boolean firstTime = ids.add(pendingTurn.id);
            if (!firstTime || totalChars > MAX_TOTAL_CHARS) {
                throw invalid();
            }
            Instant spokenAt = Instant.ofEpochMilli(pendingTurn.at);
            boolean kept = spokenAt.isAfter(now.minus(KEPT)) && !spokenAt.isAfter(now.plus(CLOCK_SKEW));
            if (kept) {
                PendingTurnRequest turnRequest = PendingTurnRequest.of(pendingTurn.id, pendingTurn.content, spokenAt);
                turnRequests.add(turnRequest);
            }
        }
        turnRequests.sort(SPOKEN_ORDER);
        return turnRequests;
    }

    private boolean isAllowed() {
        return id != null && at != null && content != null && !content.isBlank() && content.length() <= MAX_TURN_CHARS;
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.INVALID_MESSAGES);
    }
}
