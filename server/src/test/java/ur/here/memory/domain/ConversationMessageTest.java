package ur.here.memory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class ConversationMessageTest {

    @Test
    void 대화_원문은_30일이_지나면_지운다() {
        // given
        Instant now = Instant.parse("2026-12-18T03:00:00Z");

        // when
        Instant cutoff = ConversationMessage.expiredAtOrBefore(now);

        // then
        assertThat(cutoff).isEqualTo(Instant.parse("2026-11-18T03:00:00Z"));
    }
}
