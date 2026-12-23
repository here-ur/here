package ur.here.voice.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.voice.domain.enums.VoiceCallState;

/**
 * 음성 통화 한 건(voice_usage_sessions). 감시자가 쓰는 규칙(시작 확인, 끊을지 판단, 종료 기록)을 가진다.
 * 예전에는 DB 함수(confirm_voice_started, confirm_voice_watch_closed, fail_voice_watch)에 있던 규칙이다.
 */
@Entity
@Table(name = "voice_usage_sessions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class VoiceCall {

    @Id
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    /** 통화 시작 API가 브라우저에 준 통화 토큰의 해시(감시자는 쓰지 않음) */
    @Column(name = "token_hash")
    private String tokenHash;

    private VoiceCallState state;

    /** 통화 자리를 맡은 시각 */
    @Column(name = "reserved_at")
    private Instant reservedAt;

    /** 맡은 자리가 이 시각까지 시작되지 않으면 풀린다 */
    @Column(name = "reservation_expires_at")
    private Instant reservationExpiresAt;

    @Column(name = "provider_session_id")
    private String providerSessionId;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "deadline_at")
    private Instant deadlineAt;

    @Column(name = "close_requested_at")
    private Instant closeRequestedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "provider_usage_seconds")
    private BigDecimal providerUsageSeconds;

    /** false면 OpenAI가 통화 시작(session.started)을 아직 알리지 않은 상태. 이 동안은 사용 시간에 넣지 않는다. */
    @Column(name = "metering_start_confirmed")
    private boolean meteringStartConfirmed;

    /** 감시 대상: 진행 중이거나 끊는 중인 통화 */
    public boolean isOpen() {
        return state == VoiceCallState.ACTIVE || state == VoiceCallState.CLOSING;
    }

    /** 앱이 끝난 통화로 볼지: 이미 끝났거나, 끊어 달라는 요청이 있었다 */
    public boolean isClosedForApp() {
        return isFinished() || closeRequestedAt != null;
    }

    /** 새 통화를 막는 통화인지: 준비·진행 중이거나, 예약 시간이 아직 지나지 않았다 */
    public boolean blocksNewCall(Instant now) {
        if (state == VoiceCallState.RESERVED) {
            return reservationExpiresAt.isAfter(now);
        }
        return !isFinished();
    }

    private boolean isFinished() {
        return state == VoiceCallState.CLOSED || state == VoiceCallState.CANCELLED;
    }

    /**
     * 회원이 통화를 끝냈다. 자리만 맡은 통화는 바로 취소하고, 진행 중이면 감시자가 끊는다.
     * 연결을 준비하는 중이면 요청만 남겨 시작되자마자 끊기게 한다. 이미 끝난 통화면 false.
     */
    public boolean endByMember(Instant now) {
        if (isFinished()) {
            return false;
        }
        if (closeRequestedAt == null) {
            closeRequestedAt = Objects.requireNonNull(now, "now");
        }
        if (state == VoiceCallState.RESERVED) {
            state = VoiceCallState.CANCELLED;
        } else if (state == VoiceCallState.ACTIVE) {
            state = VoiceCallState.CLOSING;
        }
        return true;
    }

    /** 지금 끊어야 하는지: 종료 요청이 있었거나, 마감이 지났거나, 회원이 탈퇴했다 */
    public boolean closeDue(Instant now, boolean memberActive) {
        return closeRequestedAt != null || !deadlineAt.isAfter(now) || !memberActive;
    }

    /**
     * OpenAI가 통화 시작을 알렸을 때 한 번만: 이때부터 시간을 재고, 남은 시간으로 마감을 다시 정한다.
     * 마감이 지났거나 종료 요청·탈퇴가 있으면 남은 시간을 0으로 보고 바로 끊는 상태로 둔다.
     */
    public void confirmStart(Instant now, long remainingSeconds, boolean memberActive) {
        if (meteringStartConfirmed) {
            return;
        }
        long remaining = Math.max(0, remainingSeconds);
        if (closeDue(now, memberActive)) {
            remaining = 0;
        }
        meteringStartConfirmed = true;
        startedAt = now;
        deadlineAt = now.plus(Duration.ofSeconds(remaining));
        if (remaining == 0) {
            requestClose(now);
        } else {
            state = VoiceCallState.ACTIVE;
        }
    }

    /**
     * OpenAI가 통화가 닫혔다고 알렸을 때(session.closed). 시작이 확인된 통화만 사용 시간으로 남긴다.
     * 이미 닫힌 통화는 그대로 둔다(같은 알림이 두 번 와도 안전).
     */
    public void closeObserved(Instant now, BigDecimal usageSeconds) {
        if (isFinished()) {
            return;
        }
        if (usageSeconds != null && usageSeconds.signum() < 0) {
            throw new IllegalArgumentException("usageSeconds must not be negative");
        }
        if (meteringStartConfirmed) {
            state = VoiceCallState.CLOSED;
            endedAt = now;
        } else {
            state = VoiceCallState.CANCELLED;
            endedAt = null;
        }
        providerUsageSeconds = usageSeconds;
    }

    /**
     * 끊어 달라는 요청을 남긴다. 감시자가 끊는 걸 확인하지 못했을 때도 이 상태로 두어,
     * 다음 감시자가 다시 끊게 한다(불확실하면 풀지 않는다: 요금 보호).
     */
    public void requestClose(Instant now) {
        if (!isOpen()) {
            return;
        }
        state = VoiceCallState.CLOSING;
        if (closeRequestedAt == null) {
            closeRequestedAt = Objects.requireNonNull(now, "now");
        }
    }
}
