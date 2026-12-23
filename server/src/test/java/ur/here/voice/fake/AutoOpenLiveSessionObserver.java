package ur.here.voice.fake;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import ur.here.voice.service.port.LiveSessionObserver;

/** 가짜 OpenAI 연결. 붙으면 곧 열리고, 끊어 달라고 하면 닫혔다고 알려 준다 */
public final class AutoOpenLiveSessionObserver implements LiveSessionObserver {

    private static final Duration OPEN_DELAY = Duration.ofMillis(20);

    private final Executor delayed = CompletableFuture.delayedExecutor(OPEN_DELAY.toMillis(), TimeUnit.MILLISECONDS);
    private final List<String> closedSessionIds = new CopyOnWriteArrayList<>();
    private volatile boolean confirmsClose = true;

    /** 끊어 달라고 해도 닫혔다는 답 없이 연결만 끊긴다 */
    public void stopConfirmingClose() {
        confirmsClose = false;
    }

    public void reset() {
        confirmsClose = true;
        closedSessionIds.clear();
    }

    public List<String> closedSessionIds() {
        return List.copyOf(closedSessionIds);
    }

    @Override
    public Connection attach(String providerSessionId, Listener listener) {
        delayed.execute(listener::onOpen);
        return new Connection() {
            @Override
            public void sendClose() {
                closedSessionIds.add(providerSessionId);
                if (confirmsClose) {
                    listener.onEvent("session.closed", null);
                } else {
                    listener.onClosed();
                }
            }

            @Override
            public void terminate() {
            }
        };
    }
}
