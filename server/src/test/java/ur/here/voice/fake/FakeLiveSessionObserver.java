package ur.here.voice.fake;

import java.math.BigDecimal;
import ur.here.voice.service.port.LiveSessionObserver;

/** 가짜 OpenAI 연결. 테스트가 열림·이벤트·오류를 직접 보낸다 */
public final class FakeLiveSessionObserver implements LiveSessionObserver {

    private Listener listener;
    private int closesSent;
    private boolean terminated;

    @Override
    public Connection attach(String providerSessionId, Listener listener) {
        this.listener = listener;
        return new Connection() {
            @Override
            public void sendClose() {
                closesSent++;
            }

            @Override
            public void terminate() {
                terminated = true;
            }
        };
    }

    public void open() {
        listener.onOpen();
    }

    public void event(String type) {
        listener.onEvent(type, null);
    }

    public void closed(BigDecimal usageSeconds) {
        listener.onEvent("session.closed", usageSeconds);
    }

    public void socketError() {
        listener.onError();
    }

    public int closesSent() {
        return closesSent;
    }

    public boolean terminated() {
        return terminated;
    }
}
