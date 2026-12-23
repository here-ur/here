package ur.here.common.quota;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RequestCountTest {

    private static final int LIMIT = 2;

    private final Instant now = Instant.parse("2026-12-16T03:00:40Z");
    private final RequestCount requestCount = RequestCount.empty(UUID.randomUUID(), RequestKind.CHAT, RequestCount.MINUTE_SECONDS);

    @Test
    void 한도만큼_요청하면_그_1분_동안은_더_요청할_수_없다() {
        // given
        requestCount.increase(now);
        boolean fullAfterOne = requestCount.isFull(LIMIT, now);
        requestCount.increase(now);

        // when / then
        assertThat(fullAfterOne).isFalse();
        assertThat(requestCount.isFull(LIMIT, now)).isTrue();
        assertThat(requestCount.secondsUntilNextWindow(now)).isEqualTo(20);
    }

    @Test
    void 다음_1분이_되면_1부터_다시_센다() {
        // given
        requestCount.increase(now);
        requestCount.increase(now);
        Instant nextMinute = Instant.parse("2026-12-16T03:01:00Z");

        // when
        boolean fullInNextMinute = requestCount.isFull(LIMIT, nextMinute);
        requestCount.increase(nextMinute);

        // then
        assertThat(fullInNextMinute).isFalse();
        assertThat(requestCount.getUsed()).isEqualTo(1);
    }
}
