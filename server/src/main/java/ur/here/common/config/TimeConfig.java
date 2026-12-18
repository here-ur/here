package ur.here.common.config;

import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 시간은 Clock으로 주입받는다(테스트에서 가짜 시계). 스케줄러(@Scheduled)를 켠다.
 */
@Configuration
@EnableScheduling
class TimeConfig {

    /** Postgres와 같은 마이크로초 단위 시계. 리눅스의 나노초 시각이 DB에 반올림돼 메모리 값과 달라지는 것을 막는다 */
    @Bean
    Clock clock() {
        Duration postgresPrecision = Duration.ofNanos(1_000);
        return Clock.tick(Clock.systemUTC(), postgresPrecision);
    }
}
