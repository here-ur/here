package ur.here.voice.fake;

import ur.here.voice.domain.dto.LiveSessionRequest;
import ur.here.voice.domain.dto.LiveSessionResult;
import ur.here.voice.service.port.LiveSessionClient;

/** 가짜 OpenAI. 정해 둔 통화를 만들어 주거나 정해 둔 예외를 던진다 */
public final class FakeLiveSessionClient implements LiveSessionClient {

    private LiveSessionResult session = LiveSessionResult.of("sess_1", "v=0 answer", "model", "voice");
    private RuntimeException failure;
    private Runnable whileCreating = () -> { };
    private boolean configured = true;
    private int createdCount;

    public void answer(LiveSessionResult session) {
        this.session = session;
    }

    public void failWith(RuntimeException failure) {
        this.failure = failure;
    }

    /** OpenAI가 통화를 만드는 사이 일어날 일 */
    public void whileCreating(Runnable whileCreating) {
        this.whileCreating = whileCreating;
    }

    public void removeKey() {
        configured = false;
    }

    public int createdCount() {
        return createdCount;
    }

    @Override
    public boolean isConfigured() {
        return configured;
    }

    @Override
    public LiveSessionResult create(LiveSessionRequest request) {
        createdCount++;
        whileCreating.run();
        if (failure != null) {
            throw failure;
        }
        return session;
    }
}
