package ur.here.memory.service;

import jakarta.annotation.PreDestroy;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 방금 저장한 대화를 비동기로 바로 요약한다. 다음 대화에서 기억할 수 있게 5분마다 도는 작업을 기다리지 않는다.
 * 서버가 꺼져 큐가 사라지거나 실패한 묶음은 5분마다 도는 작업이 다시 요약한다.
 */
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(MemoryWorkerProperties.class)
public class ConversationSummaryQueue {

    private final ConversationSummaryWorker conversationSummaryWorker;
    private final MemoryWorkerProperties memoryWorkerProperties;

    /** 단일 스레드. 저장이 몰려도 AI 호출과 DB 커넥션을 한꺼번에 쓰지 않는다 */
    private final ExecutorService summaryExecutor =
            Executors.newSingleThreadExecutor(Thread.ofVirtual().name("conversation-summary").factory());

    public void add(UUID userId, UUID batchId) {
        if (memoryWorkerProperties.isEnabled()) {
            summaryExecutor.execute(() -> conversationSummaryWorker.runFor(userId, batchId));
        }
    }

    @PreDestroy
    void stop() {
        summaryExecutor.shutdownNow();
    }
}
