package ur.here.memory.domain.dto;

import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.memory.domain.enums.MemoryStatus;

/**
 * 회원이 보는 기억 하나. summary는 복호화한 요약이라 로그에 찍히지 않게 toString을 만들지 않는다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class MemoryResult {

    private final UUID id;
    private final MemoryStatus status;
    private final Instant createdAt;
    private final Instant updatedAt;
    private final String summary;

    public static MemoryResult of(UUID id, MemoryStatus status, Instant createdAt, Instant updatedAt, String summary) {
        return new MemoryResult(id, status, createdAt, updatedAt, summary);
    }
}
