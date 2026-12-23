package ur.here.chat.domain.context;

import java.time.Instant;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 지금 하는 말과 관련 있는 기억. summary는 개인 기록이라 로그에 찍히지 않게 toString을 만들지 않는다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class RelatedMemory {

    private final String summary;
    /** 기억이 만들어진 시각 */
    private final Instant at;

    public static RelatedMemory of(String summary, Instant at) {
        return new RelatedMemory(summary, at);
    }
}
