package ur.here.voice.domain.dto;

import java.time.Instant;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;

/**
 * 하트비트·시작 확인 결과. STOPPED: 이 감시는 이미 끝났다(다른 쪽이 끝냄). CALL_CLOSED: 통화가 이미 닫혔다.
 * OPEN: 계속 지킨다(closeDue면 끊는다, deadlineAt은 최신 마감).
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class CallCheckResult {

    public enum Status { STOPPED, CALL_CLOSED, OPEN }

    private final Status status;
    private final boolean closeDue;
    private final Instant deadlineAt;

    /** 이 감시는 이미 끝났다(다른 쪽이 끝냄) */
    public static CallCheckResult stopped() {
        return new CallCheckResult(Status.STOPPED, false, null);
    }

    /** 통화가 이미 닫혔다 */
    public static CallCheckResult callClosed() {
        return new CallCheckResult(Status.CALL_CLOSED, false, null);
    }

    /** 통화가 열려 있다. closeDue면 끊어야 하고, deadlineAt은 최신 마감 */
    public static CallCheckResult open(boolean closeDue, Instant deadlineAt) {
        return new CallCheckResult(Status.OPEN, closeDue, deadlineAt);
    }
}
