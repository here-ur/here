package ur.here.memory.domain.dto;

import java.time.Instant;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 보관 중인 원문의 개수와 마지막으로 받은 시각. 원문을 복호화하지 않고 대화가 바뀌었는지 비교할 때 쓴다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class KeptMessageStats {

    private final long count;
    /** 원문이 없으면 null */
    private final Instant lastReceivedAt;

    public static KeptMessageStats of(long count, Instant lastReceivedAt) {
        return new KeptMessageStats(count, lastReceivedAt);
    }
}
