package ur.here.common.infrastructure;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;
import ur.here.common.service.port.SerialScheduler;

/**
 * 감시자마다 가상 스레드 하나로 이벤트·타이머를 차례로 처리한다(감시자가 끝나면 함께 정리).
 */
@Component
class ExecutorSerialSchedulerFactory implements SerialScheduler.Factory {

    @Override
    public SerialScheduler create() {
        ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(
                Thread.ofVirtual().name("voice-watch-", 0).factory());
        return new SerialScheduler() {
            @Override
            public void execute(Runnable task) {
                if (!executor.isShutdown()) {
                    executor.execute(task);
                }
            }

            @Override
            public Cancellable schedule(Duration delay, Runnable task) {
                if (executor.isShutdown()) {
                    return () -> { };
                }
                var future = executor.schedule(task, Math.max(0, delay.toMillis()), TimeUnit.MILLISECONDS);
                return () -> future.cancel(false);
            }

            @Override
            public Cancellable repeat(Duration every, Runnable task) {
                if (executor.isShutdown()) {
                    return () -> { };
                }
                long everyMillis = every.toMillis();
                var future = executor.scheduleWithFixedDelay(task, everyMillis, everyMillis, TimeUnit.MILLISECONDS);
                return () -> future.cancel(false);
            }

            @Override
            public void shutdown() {
                executor.shutdown();
            }
        };
    }
}
