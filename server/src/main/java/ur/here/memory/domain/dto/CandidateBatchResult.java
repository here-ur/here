package ur.here.memory.domain.dto;

import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.memory.domain.ConversationMemory;
import ur.here.memory.domain.enums.MemoryStatus;

/**
 * 요약 후보인 대화 묶음 하나와 그 묶음 기억 행의 상태. 기억 행이 아직 없으면(처음) status가 비어 있다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class CandidateBatchResult {

    private final UUID userId;
    private final UUID batchId;
    private final MemoryStatus status;
    private final int attempts;
    private final Instant lastTriedAt;

    /** 기억 행이 아직 없는 묶음(처음 요약) */
    public static CandidateBatchResult firstTime(UUID userId, UUID batchId) {
        return new CandidateBatchResult(userId, batchId, null, 0, null);
    }

    /** 이미 시도한 적 있는 묶음 */
    public static CandidateBatchResult tried(UUID userId, UUID batchId, MemoryStatus status, int attempts, Instant lastTriedAt) {
        return new CandidateBatchResult(userId, batchId, status, attempts, lastTriedAt);
    }

    /** 지금 요약할 차례인지: 처음이거나, ConversationMemory 규칙상 다시 시작할 때가 됐다 */
    public boolean isDue(Instant now) {
        if (status == null) {
            return true;
        }
        return ConversationMemory.isRetryDue(status, attempts, lastTriedAt, now);
    }
}
