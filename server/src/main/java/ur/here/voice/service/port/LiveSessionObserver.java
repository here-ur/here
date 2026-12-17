package ur.here.voice.service.port;

import java.math.BigDecimal;

/**
 * OpenAI 음성 세션에 '지켜보기 전용'으로 붙는 포트. 제어 이벤트(시작·종료·오류)만 쓰고, 대화 내용은 읽거나 남기지 않는다.
 */
public interface LiveSessionObserver {

    Connection attach(String providerSessionId, Listener listener);

    interface Connection {

        /** OpenAI에 통화를 끊어 달라고 보낸다 */
        void sendClose();

        /** 연결을 바로 끊는다 */
        void terminate();
    }

    interface Listener {

        void onOpen();

        /** type: session.started, session.closed, error 등. usageSeconds는 session.closed일 때만 */
        void onEvent(String type, BigDecimal usageSeconds);

        void onError();

        void onClosed();
    }
}
