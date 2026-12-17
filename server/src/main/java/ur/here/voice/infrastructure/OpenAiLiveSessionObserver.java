package ur.here.voice.infrastructure;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ur.here.voice.service.port.LiveSessionObserver;

/**
 * OpenAI 음성 세션에 지켜보기 전용(attach)으로 붙는다. 이벤트 종류와 사용 초만 읽고, 내용은 버린다.
 */
@Component
class OpenAiLiveSessionObserver implements LiveSessionObserver {

    private static final String LIVE_SESSIONS_URL = "wss://api.openai.com/v1/live/sessions";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final int MAX_MESSAGE_CHARS = 512 * 1024;

    private final String apiKey;
    private final JsonMapper jsonMapper;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();

    // 키는 비밀값 파일(here.openai.api-key)로만 받는다
    OpenAiLiveSessionObserver(@Value("${here.openai.api-key:}") String apiKey, JsonMapper jsonMapper) {
        this.apiKey = apiKey.trim();
        this.jsonMapper = jsonMapper;
    }

    /** OpenAI 통화에 지켜보기 전용으로 붙는다. 연결은 비동기로 열리고 결과는 listener로 알린다 */
    @Override
    public Connection attach(String providerSessionId, Listener listener) {
        if (apiKey.isEmpty()) {
            throw new IllegalStateException("here.openai.api-key is not configured");
        }
        String encodedId = URLEncoder.encode(providerSessionId, StandardCharsets.UTF_8);
        URI uri = URI.create(LIVE_SESSIONS_URL + "/" + encodedId + "/attach");
        OpenAiConnection connection = new OpenAiConnection();
        httpClient.newWebSocketBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .header("Authorization", "Bearer " + apiKey)
                .buildAsync(uri, new Messages(listener))
                .whenComplete((socket, error) -> {
                    if (error != null) {
                        listener.onError();
                        return;
                    }
                    connection.socket = socket;
                    listener.onOpen();
                });
        return connection;
    }

    /** 열린 웹소켓 하나. 연결이 열리기 전에는 socket이 비어 있다 */
    private static final class OpenAiConnection implements Connection {

        // 연결을 연 스레드가 넣고 감시자 스레드가 읽는다
        private volatile WebSocket socket;

        /** OpenAI에 통화를 끊어 달라고 보낸다 */
        @Override
        public void sendClose() {
            if (socket == null) {
                throw new IllegalStateException("not connected");
            }
            String closeEvent = "{\"type\":\"session.close\",\"event_id\":\"" + UUID.randomUUID() + "\"}";
            socket.sendText(closeEvent, true);
        }

        /** 웹소켓을 바로 끊는다 */
        @Override
        public void terminate() {
            if (socket != null) {
                socket.abort();
            }
        }
    }

    /** 조각난 텍스트를 모아 한 이벤트로 읽는다. 너무 크면 버린다 */
    private final class Messages implements WebSocket.Listener {

        private final Listener listener;
        private final StringBuilder buffer = new StringBuilder();
        private boolean oversized;

        Messages(Listener listener) {
            this.listener = listener;
        }

        /** 텍스트 조각을 받는다. 마지막 조각이면 모아서 한 이벤트로 넘긴다 */
        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            collect(data);
            if (last) {
                if (!oversized) {
                    dispatch(buffer.toString());
                }
                buffer.setLength(0);
                oversized = false;
            }
            webSocket.request(1);
            return null;
        }

        /** 조각을 버퍼에 모은다. 너무 크면 이 메시지는 버린다 */
        private void collect(CharSequence data) {
            if (oversized) {
                return;
            }
            boolean tooBig = buffer.length() + data.length() > MAX_MESSAGE_CHARS;
            if (tooBig) {
                oversized = true;
                buffer.setLength(0);
                return;
            }
            buffer.append(data);
        }

        /** 이벤트 종류와 사용 초만 꺼내 감시자에게 넘긴다(내용은 읽지 않음) */
        private void dispatch(String message) {
            JsonNode event;
            try {
                event = jsonMapper.readTree(message);
            } catch (RuntimeException e) {
                return;
            }
            String type = event.path("type").asString("");
            BigDecimal usage = null;
            JsonNode seconds = event.path("usage").path("seconds");
            if (seconds.isNumber()) {
                usage = seconds.decimalValue();
            }
            listener.onEvent(type, usage);
        }

        /** OpenAI가 연결을 닫았다 */
        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            listener.onClosed();
            return null;
        }

        /** 연결 오류 */
        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            listener.onError();
        }
    }
}
