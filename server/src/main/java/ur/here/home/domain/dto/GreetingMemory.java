package ur.here.home.domain.dto;

import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 홈 인사의 소재로 살펴볼 기억 하나. 복호화한 요약이라 로그에 찍히지 않게 toString을 만들지 않는다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class GreetingMemory {

    private final UUID id;
    private final String summary;
    private final Instant updatedAt;

    public static GreetingMemory of(UUID id, String summary, Instant updatedAt) {
        return new GreetingMemory(id, summary, updatedAt);
    }
}
