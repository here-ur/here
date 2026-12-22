package ur.here.memory.service;

import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 기억·대화 기록 기능 스위치(Next의 MEMORY_ENABLED). 꺼져 있으면 앱은 이 기기 기록만 쓴다.
 * 요약·정리 작업을 켜는 here.memory-worker.enabled와는 따로다.
 */
@Getter
@ConfigurationProperties("here.memory")
public class MemoryProperties {

    private final boolean enabled;

    public MemoryProperties(boolean enabled) {
        this.enabled = enabled;
    }
}
