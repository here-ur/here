package ur.here.common.security;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/**
 * Supabase Auth의 공개 키 주소(/auth/v1/.well-known/jwks.json)만 흉내 내는 로컬 HTTP 서버.
 */
public final class FakeAuthServer implements AutoCloseable {

    private final HttpServer server;
    private volatile String jwks = "{\"keys\":[]}";

    private FakeAuthServer(HttpServer server) {
        this.server = server;
    }

    public static FakeAuthServer start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            FakeAuthServer fake = new FakeAuthServer(server);
            server.createContext("/auth/v1/.well-known/jwks.json", exchange -> {
                byte[] body = fake.jwks.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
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

    public void serve(String jwks) {
        this.jwks = jwks;
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
