package ur.here.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class TimeConfigTest {

    @Test
    void 서버_시계는_DB와_같은_마이크로초_단위다() {
        // given: 리눅스는 나노초까지 재서, 그대로 두면 DB(마이크로초)에 반올림돼 저장된 값과 달라진다
        Clock clock = new TimeConfig().clock();

        // when
        Instant now = clock.instant();

        // then
        assertThat(now.getNano() % 1_000).isZero();
    }
}
