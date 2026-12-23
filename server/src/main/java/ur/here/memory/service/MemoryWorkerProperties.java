package ur.here.memory.service;

import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 대화 요약·기억 정리 작업 스위치. 유료 AI를 부르므로 기본은 꺼져 있다.
 */
@Getter
@ConfigurationProperties("here.memory-worker")
public class MemoryWorkerProperties {

    private final boolean enabled;

    public MemoryWorkerProperties(boolean enabled) {
        this.enabled = enabled;
    }
}
