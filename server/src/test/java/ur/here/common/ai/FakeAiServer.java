package ur.here.common.ai;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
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
    /** 요청이 동시에 와서 순서를 알 수 없을 때 쓰는, 주소마다 늘 같은 응답 */
    private final Map<String, Reply> repliesByPath = new HashMap<>();
    private final List<Received> received = new ArrayList<>();
    private Runnable beforeReply = () -> { };
    private volatile boolean bodyStalled;
    private volatile CountDownLatch stallReleased = new CountDownLatch(1);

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
                String path = exchange.getRequestURI().getPath();
                Reply reply;
                synchronized (fake) {
                    fake.received.add(new Received(path, authorization, requestBody));
                    fake.beforeReply.run();
                    reply = fake.nextReply(path);
                }
                byte[] body = reply.getBody().getBytes(StandardCharsets.UTF_8);
                reply.getHeaders().forEach((name, value) -> exchange.getResponseHeaders().add(name, value));
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(reply.getStatus(), body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    if (fake.bodyStalled) {
                        out.write(body, 0, 1);
                        out.flush();
                        fake.awaitRelease();
                        return;
                    }
                    out.write(body);
                }
            });
            server.start();
            return fake;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private Reply nextReply(String path) {
        Reply pathReply = repliesByPath.get(path);
        if (pathReply != null) {
            return pathReply;
        }
        return replies.isEmpty() ? new Reply(500, Map.of(), "{}") : replies.poll();
    }

    /** path(예: /embeddings)로 오는 요청에는 늘 이 응답을 돌려준다 */
    public synchronized void replyTo(String path, int status, String body) {
        repliesByPath.put("/v1" + path, new Reply(status, Map.of(), body));
    }

    /** 답을 기다리는 동안 일어난 일을 흉내 낸다 */
    public synchronized void beforeReply(Runnable beforeReply) {
        this.beforeReply = beforeReply;
    }

    /** 응답 헤더와 본문 첫 글자만 보내고 멈춘다. releaseBody를 부를 때까지 이어 보내지 않는다 */
    public void stallBody() {
        stallReleased = new CountDownLatch(1);
        bodyStalled = true;
    }

    public void releaseBody() {
        bodyStalled = false;
        stallReleased.countDown();
    }

    private void awaitRelease() {
        try {
            stallReleased.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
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
        repliesByPath.clear();
        beforeReply = () -> { };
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
