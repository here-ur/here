package ur.here.common.ai;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Runyour(/responses, /embeddings)를 흉내 내는 로컬 HTTP 서버. 정해 둔 응답을 순서대로 돌려주고, 받은 요청을 기록한다.
 */
public final class FakeAiServer implements AutoCloseable {

    /** 돌려줄 응답 하나 */
    @Getter
    @RequiredArgsConstructor
    private static final class Reply {
        private final int status;
        private final Map<String, String> headers;
        private final String body;
    }

    /** 받은 요청 하나 */
    @Getter
    @RequiredArgsConstructor
    public static final class Received {
        private final String path;
        private final String authorization;
        private final String body;
    }

    private final HttpServer server;
    private final Deque<Reply> replies = new ArrayDeque<>();
    private final List<Received> received = new ArrayList<>();

    private FakeAiServer(HttpServer server) {
        this.server = server;
    }

    public static FakeAiServer start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            FakeAiServer fake = new FakeAiServer(server);
            server.createContext("/v1/", exchange -> {
                String requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String authorization = exchange.getRequestHeaders().getFirst("Authorization");
                Reply reply;
                synchronized (fake) {
                    fake.received.add(new Received(exchange.getRequestURI().getPath(), authorization, requestBody));
                    reply = fake.replies.isEmpty() ? new Reply(500, Map.of(), "{}") : fake.replies.poll();
                }
                byte[] body = reply.getBody().getBytes(StandardCharsets.UTF_8);
                reply.getHeaders().forEach((name, value) -> exchange.getResponseHeaders().add(name, value));
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(reply.getStatus(), body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            });
            server.start();
            return fake;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public synchronized void reply(int status, String body) {
        replies.add(new Reply(status, Map.of(), body));
    }

    public synchronized void reply(int status, Map<String, String> headers, String body) {
        replies.add(new Reply(status, headers, body));
    }

    /** 앞 테스트가 남긴 응답과 기록을 비운다 */
    public synchronized void clear() {
        replies.clear();
        received.clear();
    }

    public synchronized List<Received> received() {
        return List.copyOf(received);
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
