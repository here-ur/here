package ur.here.voice.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.voice.domain.enums.VoiceWatchOutcome;

/**
 * "이 통화는 지금 이 감시자가 지킨다"는 기록(voice_watch_jobs). 감시자는 살아 있는 동안 하트비트를 갱신하고,
 * 갱신이 STALE_AFTER보다 오래 끊기면 다른 감시자가 이 통화를 다시 선점한다.
 */
@Entity
@Table(name = "voice_watch_jobs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class VoiceWatch {

    /** 하트비트가 이보다 오래 끊기면 감시자가 사라진 것으로 본다 */
    public static final Duration STALE_AFTER = Duration.ofSeconds(10);
    /** 통화 최대 5분 + 여유. 정리 작업이 이 시각이 한참 지난 기록을 지운다 */
    private static final Duration KEEP_FOR = Duration.ofMinutes(6);
    /** 끝난 통화의 감시 기록은 유효 기간(expiresAt)에서 이만큼 더 지나면 지운다(예전 DB 함수와 같은 기준) */
    public static final Duration DELETE_AFTER_EXPIRY = Duration.ofDays(1);

    @Id
    private UUID id;

    @Column(name = "call_id")
    private UUID callId;

    /** 예전 Vercel 방식의 작업 토큰 컬럼(NOT NULL이라 무작위 값을 넣는다). Spring 감시자는 쓰지 않는다 */
    @Column(name = "token_hash")
    private String tokenHash;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "claimed_at")
    private Instant claimedAt;

    @Column(name = "run_until")
    private Instant runUntil;

    @Column(name = "attached_at")
    private Instant attachedAt;

    @Column(name = "heartbeat_at")
    private Instant heartbeatAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    private VoiceWatchOutcome outcome;

    private VoiceWatch(UUID callId, Instant now) {
        this.id = UUID.randomUUID();
        this.callId = Objects.requireNonNull(callId, "callId");
        this.tokenHash = UnusedTokenHash.random();
        this.createdAt = now;
        this.claimedAt = now;
        this.heartbeatAt = now;
        this.expiresAt = now.plus(KEEP_FOR);
        this.runUntil = expiresAt;
    }

    /** 감시를 선점한다. 같은 통화에 살아 있는 감시자가 없는지는 선점 전에 저장소가 확인한다(findUnwatchedCallsWithLock). */
    public static VoiceWatch start(UUID callId, Instant now) {
        return new VoiceWatch(callId, Objects.requireNonNull(now, "now"));
    }

    /** 감시가 끝났는지 */
    public boolean isFinished() {
        return finishedAt != null;
    }

    /** 살아 있는 감시자인지: 끝나지 않았고 하트비트가 끊기지 않았다 */
    public boolean isAlive(Instant now) {
        return !isFinished() && heartbeatAt.isAfter(now.minus(STALE_AFTER));
    }

    /** 살아 있고 OpenAI 통화에 붙었는지 */
    public boolean isAttached(Instant now) {
        return attachedAt != null && isAlive(now);
    }

    /** OpenAI에 붙었고 아직 지키고 있음 */
    public void heartbeat(Instant now) {
        if (isFinished()) {
            throw new IllegalStateException("finished watch cannot heartbeat");
        }
        if (attachedAt == null) {
            attachedAt = now;
        }
        heartbeatAt = now;
    }

    /** 감시를 끝내고 끝난 이유를 남긴다(이미 끝났으면 그대로) */
    public void finish(VoiceWatchOutcome result, Instant now) {
        if (isFinished()) {
            return;
        }
        outcome = Objects.requireNonNull(result, "result");
        finishedAt = now;
    }
}
