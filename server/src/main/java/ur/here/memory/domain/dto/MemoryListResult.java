package ur.here.memory.domain.dto;

import java.util.List;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 회원이 보는 기억 목록.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class MemoryListResult {

    /** 회원이 기억에 동의했는지 */
    private final boolean enabled;
    /** 서버에서 기억 기능이 켜져 있는지 */
    private final boolean available;
    private final List<MemoryResult> memories;

    public static MemoryListResult of(boolean enabled, List<MemoryResult> memories) {
        return new MemoryListResult(enabled, true, List.copyOf(memories));
    }

    /** 기억 기능이 꺼져 있음 */
    public static MemoryListResult unavailable() {
        return new MemoryListResult(false, false, List.of());
    }
}
