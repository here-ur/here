package ur.here.memory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.memory.domain.enums.MemoryStatus;

/**
 * 기억 한 건(conversation_memories). 대화 묶음 하나를 요약한 결과다.
 * 요약을 시작하면 "처리 중"으로 표시하고 작업 번호(lease)를 붙여, 같은 묶음을 두 곳에서 동시에 요약하지 않게 한다.
 * 검색용 숫자(임베딩)는 pgvector 형식이라 엔티티 필드로 두지 않는다. 완료 상태면 임베딩이 꼭 있어야 하는 DB 규칙 때문에,
 * 이 클래스는 저장해도 되는지(canComplete)만 판단하고 저장은 저장소의 complete가 쿼리 하나로 한다.
 * 예전 DB 함수 conversation_retry_due, claim_conversation_batch, finish_memory, fail_memory와 같은 규칙이다.
 */
@Entity
@Table(name = "conversation_memories")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class ConversationMemory {

    /** 요약 시도 최대 횟수 */
    public static final int MAX_ATTEMPTS = 5;
    /** 처리 제한 시간. 요약을 시작하고 이 시간 안에 끝내야 결과를 저장한다. 지나면 다른 곳이 다시 시작할 수 있다 */
    public static final Duration LEASE = Duration.ofMinutes(2);
    /** 요약 최대 글자 수(암호화 전) */
    public static final int MAX_SUMMARY_CHARS = 850;
    /** 검색용 숫자를 만든 모델(DB 제약으로 이 값만 허용) */
    public static final String EMBEDDING_MODEL = "text-embedding-3-large";

    @Id
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    /** 무엇을 요약한 기억인지(대화 묶음이면 sha256("conversation:" + 묶음 ID)) */
    @Column(name = "source_key")
    private String sourceKey;

    private MemoryStatus status;

    /** 요약(암호화됨). 키 버전 0이면 빈 값 또는 암호화 전 평문 */
    private String summary;

    @Column(name = "summary_key_version")
    private short summaryKeyVersion;

    @Column(name = "embedding_model")
    private String embeddingModel;

    @Column(name = "summary_model")
    private String summaryModel;

    @Column(name = "prompt_version")
    private String promptVersion;

    /** 작업 번호. 요약을 시작할 때마다 새로 받고, 결과를 저장할 때 이 번호가 맞아야 한다 */
    private UUID lease;

    private int attempts;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    /** 대화 직후 정리에서 본 시각 */
    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    /** 새벽 정리에서 본 시각 */
    @Column(name = "nightly_reviewed_at")
    private Instant nightlyReviewedAt;

    /** 대화 묶음을 처음 요약하기 시작한다(첫 시도). DB 기본값을 쓰지 않고 모든 열을 채운다 */
    public static ConversationMemory startForBatch(UUID userId, UUID batchId, Instant now) {
        ConversationMemory memory = new ConversationMemory();
        memory.id = UUID.randomUUID();
        memory.userId = userId;
        memory.sourceKey = sourceKeyOfBatch(batchId);
        memory.status = MemoryStatus.PENDING;
        memory.summary = "";
        memory.summaryKeyVersion = 0;
        memory.embeddingModel = EMBEDDING_MODEL;
        memory.lease = UUID.randomUUID();
        memory.attempts = 1;
        memory.createdAt = now;
        memory.updatedAt = now;
        return memory;
    }

    /** 대화 묶음의 기억 키 */
    public static String sourceKeyOfBatch(UUID batchId) {
        String source = "conversation:" + batchId;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 실패 뒤 다시 시도하기까지 기다리는 시간: 1번 실패 1분, 2번 5분, 3번 30분, 그 뒤 2시간 */
    public static Duration retryWaitAfter(int attempts) {
        return switch (attempts) {
            case 1 -> Duration.ofMinutes(1);
            case 2 -> Duration.ofMinutes(5);
            case 3 -> Duration.ofMinutes(30);
            default -> Duration.ofHours(2);
        };
    }

    /** 이 시각 이전(포함)에 시작해 아직 처리 중인 행은 처리 제한 시간이 지났다 */
    public static Instant leaseEndedAtOrBefore(Instant now) {
        return now.minus(LEASE);
    }

    /** 지금 다시 요약할 때인지: 횟수가 남았고, 처리 중이면 제한 시간이 지났고, 실패면 기다릴 시간이 지났다 */
    public boolean isRetryDue(Instant now) {
        return isRetryDue(status, attempts, updatedAt, now);
    }

    /** 같은 규칙을 행 값만으로 판단한다(요약 후보를 고를 때 엔티티를 읽지 않고 쓴다) */
    public static boolean isRetryDue(MemoryStatus status, int attempts, Instant updatedAt, Instant now) {
        if (attempts >= MAX_ATTEMPTS) {
            return false;
        }
        if (status == MemoryStatus.PENDING) {
            Instant leaseEnd = updatedAt.plus(LEASE);
            return !leaseEnd.isAfter(now);
        }
        if (status == MemoryStatus.FAILED) {
            Instant retryAt = updatedAt.plus(retryWaitAfter(attempts));
            return !retryAt.isAfter(now);
        }
        return false;
    }

    /** 요약을 다시 시작한다: 새 작업 번호, 시도 횟수 +1 */
    public void retry(Instant now) {
        if (!isRetryDue(now)) {
            throw new IllegalStateException("memory is not due for retry");
        }
        this.status = MemoryStatus.PENDING;
        this.lease = UUID.randomUUID();
        this.attempts = attempts + 1;
        this.updatedAt = now;
    }

    /** 이 작업 번호로 시작한 요약이 아직 처리 중인지 */
    public boolean isHeldBy(UUID lease) {
        return status == MemoryStatus.PENDING && this.lease.equals(lease);
    }

    /** 요약 결과를 저장해도 되는지: 작업 번호가 맞고, 시작한 지 2분이 지나지 않았다(늦게 온 결과는 버림) */
    public boolean canComplete(UUID lease, Instant now) {
        Instant leaseEnd = updatedAt.plus(LEASE);
        return isHeldBy(lease) && leaseEnd.isAfter(now);
    }

    /** 요약하지 못했다. 작업 번호가 맞을 때만 실패로 남긴다(그새 다른 곳이 다시 시작했으면 그대로 둠) */
    public void fail(UUID lease, Instant now) {
        if (!isHeldBy(lease)) {
            return;
        }
        this.status = MemoryStatus.FAILED;
        this.updatedAt = now;
    }
}
