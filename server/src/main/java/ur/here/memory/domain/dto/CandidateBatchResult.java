package ur.here.memory.domain.dto;

import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 요약할 차례일 수 있는 대화 묶음 하나(후보). 실제로 차례인지는 요약을 시작할 때(claim) 확인한다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class CandidateBatchResult {

    private final UUID userId;
    private final UUID batchId;

    public static CandidateBatchResult of(UUID userId, UUID batchId) {
        return new CandidateBatchResult(userId, batchId);
    }
}
