package ur.here.voice.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.voice.service.port.LiveSessionObserver;

/**
 * 시작에 실패한 통화를 OpenAI에서 끊고, 정말 끊겼는지까지 확인한다. 끊지 않으면 요금이 계속 나간다.
 */
@Component
@RequiredArgsConstructor
class LiveSessionCloser {

    private static final Duration TIMEOUT = Duration.ofSeconds(8);
    private static final String CLOSED_EVENT = "session.closed";

    private final LiveSessionObserver liveSessionObserver;

    /** OpenAI가 닫혔다고 알려 왔을 때만 true */
    boolean close(String sessionId) {
        CloseListener listener = new CloseListener();
        LiveSessionObserver.Connection connection = null;
        long endNanos = System.nanoTime() + TIMEOUT.toNanos();
        try {
            connection = liveSessionObserver.attach(sessionId, listener);
            // 연결이 열린 뒤에만 종료를 보낼 수 있다
            listener.opened.get(TIMEOUT.toNanos(), TimeUnit.NANOSECONDS);
            connection.sendClose();
            // 연결·종료 확인을 합쳐 TIMEOUT 안에 끝낸다
            long remainingNanos = Math.max(0, endNanos - System.nanoTime());
            return listener.closed.get(remainingNanos, TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            return false;
        } finally {
            if (connection != null) {
                connection.terminate();
            }
        }
    }

    /** 연결이 열린 것과 통화가 닫힌 것을 기다릴 수 있게 한다 */
    private static final class CloseListener implements LiveSessionObserver.Listener {

        private final CompletableFuture<Void> opened = new CompletableFuture<>();
        private final CompletableFuture<Boolean> closed = new CompletableFuture<>();

        @Override
        public void onOpen() {
            opened.complete(null);
        }

        @Override
        public void onEvent(String type, BigDecimal usageSeconds) {
            if (CLOSED_EVENT.equals(type)) {
                closed.complete(true);
            }
        }

        @Override
        public void onError() {
            fail();
        }

        @Override
        public void onClosed() {
            fail();
        }

        private void fail() {
            opened.completeExceptionally(new IllegalStateException("connection lost"));
            closed.complete(false);
        }
    }
}
