package ur.here.common.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 시간은 Clock으로 주입받는다(테스트에서 가짜 시계). 스케줄러(@Scheduled)를 켠다.
 */
@Configuration
@EnableScheduling
class TimeConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
