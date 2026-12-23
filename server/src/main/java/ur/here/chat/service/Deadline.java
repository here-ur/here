package ur.here.chat.service;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 여러 작업이 함께 쓰는 마감 시각. 하나가 오래 걸리면 나머지가 쓸 시간도 줄어든다.
 */
public final class Deadline {

    private final long endNanos;

    private Deadline(long endNanos) {
        this.endNanos = endNanos;
    }

    public static Deadline after(Duration timeout) {
        return new Deadline(System.nanoTime() + timeout.toNanos());
    }

    /** 남은 시간. 지났으면 0 */
    public Duration remaining() {
        long remainingNanos = Math.max(0, endNanos - System.nanoTime());
        return Duration.ofNanos(remainingNanos);
    }

    /** 마감까지 결과를 기다린다. 늦으면 작업을 취소하고 예외 */
    public <T> T await(Future<T> future) {
        try {
            return future.get(remaining().toNanos(), TimeUnit.NANOSECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw new IllegalStateException("task failed", e.getCause());
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new IllegalStateException("deadline exceeded", e);
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted", e);
        }
    }
}
