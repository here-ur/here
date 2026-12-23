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
import ur.here.common.jpa.AssignedIdEntity;
import ur.here.voice.domain.enums.VoiceCallState;

/**
 * 음성 통화 한 건(voice_usage_sessions). 감시자가 쓰는 규칙(시작 확인, 끊을지 판단, 종료 기록)을 가진다.
 * 예전에는 DB 함수(confirm_voice_started, confirm_voice_watch_closed, fail_voice_watch)에 있던 규칙이다.
 */
@Entity
@Table(name = "voice_usage_sessions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class VoiceCall extends AssignedIdEntity<UUID> {

    /**
     * 만들기는 예약 마감 전에만 시작하고 OpenAI 요청은 그 뒤 20초(연결 5초 + 응답 15초) 안에 끝난다.
     * 예약 마감에서 이만큼 지나도 생성 중이면, 결과를 모른 채 실패했거나 서버가 도중에 멈춘 통화다.
     */
    private static final Duration CREATION_GRACE = Duration.ofSeconds(60);

    @Id
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    /** 예전 통화 토큰 해시 컬럼(NOT NULL이라 무작위 값을 넣는다). 통화를 만든 서버가 끝까지 감시하므로 쓰지 않는다 */
    @Column(name = "token_hash")
    private String tokenHash;

    private VoiceCallState state;

    /** 예약 시각 */
    @Column(name = "reserved_at")
    private Instant reservedAt;

    /** 예약 만료 시각. 생성 포기 기준(CREATION_GRACE)도 이 시각에서 센다 */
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

    private VoiceCall(UUID id, UUID userId, Instant now, Duration holdFor) {
        this.id = Objects.requireNonNull(id, "id");
        this.userId = Objects.requireNonNull(userId, "userId");
        this.tokenHash = UnusedTokenHash.random();
        this.state = VoiceCallState.CREATING;
        this.reservedAt = now;
        this.reservationExpiresAt = now.plus(holdFor);
    }

    /** 예약과 동시에 생성 중으로 둔다(OpenAI 요청 직전). 한도·다른 통화·탈퇴 여부는 호출 전에 확인한다 */
    public static VoiceCall startCreation(UUID id, UUID userId, Instant now, Duration holdFor) {
        return new VoiceCall(id, userId, now, holdFor);
    }

    /** OpenAI에 통화가 만들어지지 않은 것이 확실할 때만 예약을 취소한다 */
    public void cancelCreation() {
        if (state == VoiceCallState.CREATING) {
            state = VoiceCallState.CANCELLED;
        }
    }

    /** 만료된 예약과, 결과를 모른 채 CREATION_GRACE가 지난 생성을 취소한다 */
    public void releaseAbandoned(Instant now) {
        boolean waiting = state == VoiceCallState.RESERVED || state == VoiceCallState.CREATING;
        if (waiting && !blocksNewCall(now)) {
            state = VoiceCallState.CANCELLED;
        }
    }

    /**
     * OpenAI에 통화가 만들어졌다. 시작이 확인될 때까지 prepareFor만 기다린다(사용 시간에는 넣지 않음).
     * 그사이 종료 요청이 있었으면 바로 끊는 상태로 둔다. 같은 통화로 다시 불러도 안전하다(멱등).
     */
    public boolean prepare(String createdSessionId, Instant now, Duration prepareFor) {
        if (isOpen()) {
            return createdSessionId.equals(providerSessionId);
        }
        if (state != VoiceCallState.CREATING) {
            return false;
        }
        providerSessionId = createdSessionId;
        startedAt = now;
        deadlineAt = now.plus(prepareFor);
        meteringStartConfirmed = false;
        state = closeRequestedAt == null ? VoiceCallState.ACTIVE : VoiceCallState.CLOSING;
        return true;
    }

    /** 감시 대상: 진행 중이거나 끊는 중인 통화 */
    public boolean isOpen() {
        return state == VoiceCallState.ACTIVE || state == VoiceCallState.CLOSING;
    }

    /** 앱이 끝난 통화로 볼지: 이미 끝났거나, 끊어 달라는 요청이 있었다 */
    public boolean isClosedForApp() {
        return isFinished() || closeRequestedAt != null;
    }

    /** 새 통화를 막는 통화인지: 진행 중이거나, 예약·생성을 기다리는 시간이 아직 지나지 않았다 */
    public boolean blocksNewCall(Instant now) {
        if (state == VoiceCallState.RESERVED) {
            return reservationExpiresAt.isAfter(now);
        }
        if (state == VoiceCallState.CREATING) {
            Instant creationGivenUpAt = reservationExpiresAt.plus(CREATION_GRACE);
            return creationGivenUpAt.isAfter(now);
        }
        return !isFinished();
    }

    private boolean isFinished() {
        return state == VoiceCallState.CLOSED || state == VoiceCallState.CANCELLED;
    }

    /**
     * 회원이 통화를 끝냈다. 예약만 된 통화는 바로 취소하고, 진행 중이면 감시자가 끊는다.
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

    /** 지금 이야기할 수 있는 통화인지: 시작이 확인됐고, 끊을 이유가 없다 */
    public boolean isTalking(Instant now, boolean memberActive) {
        return state == VoiceCallState.ACTIVE && meteringStartConfirmed && !closeDue(now, memberActive);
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
        // 남은 시간이 없거나 끊을 이유가 있으면 마감을 지금으로 두고 바로 끊는다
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
        // 시작 확인 전에 닫혔으면 쓴 시간이 없으므로 취소로 남긴다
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
     * 다음 감시자가 다시 끊게 한다(불확실하면 해제하지 않는다: 요금 보호).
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
