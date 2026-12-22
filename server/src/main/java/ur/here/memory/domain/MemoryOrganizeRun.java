package ur.here.memory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import ur.here.memory.domain.enums.RunOutcome;

/**
 * 기억 정리 작업 한 번의 기록(context_worker_runs). 회원마다 진행 중인 정리가 있는지, 오늘 몇 번 실패했는지를 여기서 판단한다.
 * 예전 DB 함수 issue_context_work, claim_context_work, finish_context_work와 같은 규칙이다.
 * token_hash·snapshot은 이관 전 Next가 정리할 때 쓰던 칸이다(이관 뒤 삭제). Spring은 같은 서버 안에서 작업을 이어 가서 쓰지 않는다(토큰 칸은 필수라 무작위 값).
 */
@Entity
@Table(name = "context_worker_runs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class MemoryOrganizeRun {

    /** 처리 제한 시간. 정리를 시작하고 이 시간 안에 끝내야 결과를 저장한다 */
    public static final Duration LEASE = Duration.ofMinutes(2);
    /** 회원당 하루(한국 날짜) 새벽 정리 실패 허용 횟수. 이만큼 실패하면 그날은 더 시도하지 않는다 */
    public static final int DAILY_FAILURE_LIMIT = 3;
    /** 작업 기록 보관 기간 */
    public static final Duration KEEP_FOR = Duration.ofDays(7);
    /** "오늘"을 정하는 시간대 */
    public static final ZoneId DAY_ZONE = ZoneId.of("Asia/Seoul");
    private static final SecureRandom RANDOM = new SecureRandom();

    @Id
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    /** 이관 전 DB가 Next에 정리를 맡길 때 준 토큰의 해시(Spring은 쓰지 않음, 이관 뒤 삭제) */
    @Column(name = "token_hash")
    private String tokenHash;

    /** 새벽 정리면 true, 대화 직후 정리면 false */
    private boolean nightly;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "claimed_at")
    private Instant claimedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    /** 시작할 때 본 대화 요약 버전. 저장할 때 바뀌었으면 결과를 버린다 */
    private Long revision;

    /** 이관 전 Next가 정리를 시작할 때 본 기억을 적어 두던 칸(Spring은 쓰지 않음, 이관 뒤 삭제) */
    @JdbcTypeCode(SqlTypes.JSON)
    private String snapshot;

    /** 대화 요약에 반영할 대화 묶음 */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "batch_ids")
    private UUID[] batchIds;

    private RunOutcome outcome;

    /** 새벽 정리를 시작한다(처리 제한 시간 2분) */
    public static MemoryOrganizeRun startNightly(UUID userId, long revision, List<UUID> batchIds, Instant now) {
        MemoryOrganizeRun run = new MemoryOrganizeRun();
        run.id = UUID.randomUUID();
        run.userId = userId;
        run.tokenHash = randomTokenHash();
        run.nightly = true;
        run.createdAt = now;
        run.expiresAt = now.plus(LEASE);
        run.claimedAt = now;
        run.revision = revision;
        run.batchIds = batchIds.toArray(new UUID[0]);
        return run;
    }

    /** 한국 날짜로 오늘이 시작된 시각 */
    public static Instant dayStart(Instant now) {
        LocalDate today = LocalDate.ofInstant(now, DAY_ZONE);
        return today.atStartOfDay(DAY_ZONE).toInstant();
    }

    /** 이 시각 이전에 만든 작업 기록은 보관 기간이 끝났다 */
    public static Instant expiredBefore(Instant now) {
        return now.minus(KEEP_FOR);
    }

    /** 아직 끝나지 않았고 처리 제한 시간 안인지(진행 중) */
    public boolean isActive(Instant now) {
        return completedAt == null && expiresAt.isAfter(now);
    }

    /** 오늘의 새벽 정리 실패인지: 실패로 끝났거나, 끝내지 못한 채 처리 제한 시간이 지났다 */
    public boolean isNightlyFailureSince(Instant dayStart, Instant now) {
        if (!nightly || createdAt.isBefore(dayStart)) {
            return false;
        }
        boolean timedOut = completedAt == null && !expiresAt.isAfter(now);
        return outcome == RunOutcome.FAILED || timedOut;
    }

    /** 결과를 저장해도 되는지: 시작했고, 아직 끝나지 않았고, 처리 제한 시간 안이다 */
    public boolean canComplete(Instant now) {
        return claimedAt != null && isActive(now);
    }

    /** 정리를 저장했다 */
    public void complete(Instant now) {
        this.completedAt = now;
        this.outcome = RunOutcome.READY;
    }

    /** 정리하지 못했다. 이미 끝난 기록은 그대로 둔다 */
    public void fail(Instant now) {
        if (completedAt != null) {
            return;
        }
        this.completedAt = now;
        this.outcome = RunOutcome.FAILED;
    }

    private static String randomTokenHash() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
