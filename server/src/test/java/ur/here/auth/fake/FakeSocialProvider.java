package ur.here.auth.fake;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

/** 카카오·구글의 토큰 주소와 공개 키 주소를 흉내 내는 로컬 HTTP 서버 */
public final class FakeSocialProvider {

    public static final String ISSUER = "https://social.here.test";

    private final HttpServer server;
    private final RSAKey signingKey;
    private volatile String idToken = "";
    private volatile String lastTokenRequest = "";

    private FakeSocialProvider(HttpServer server, RSAKey signingKey) {
        this.server = server;
        this.signingKey = signingKey;
    }

    public static FakeSocialProvider start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            RSAKey signingKey = new RSAKeyGenerator(2048).keyID("social-test").generate();
            FakeSocialProvider provider = new FakeSocialProvider(server, signingKey);
            server.createContext("/token", provider::answerToken);
            server.createContext("/jwks", provider::answerKeys);
            server.start();
            return provider;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    /** 서버가 코드를 토큰으로 바꿀 때 보낸 본문 */
    public String lastTokenRequest() {
        return lastTokenRequest;
    }

    /** 다음 로그인에서 이 사람의 ID 토큰을 준다 */
    public void signIn(String providerId, String audience, String nonce) {
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(600);
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience(audience)
                .subject(providerId)
                .claim("nonce", nonce)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(expiresAt))
                .build();
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signingKey.getKeyID()).build();
        SignedJWT signedToken = new SignedJWT(header, claims);
        try {
            signedToken.sign(new RSASSASigner(signingKey));
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
        this.idToken = signedToken.serialize();
    }

    private void answerToken(HttpExchange exchange) throws IOException {
        byte[] requestBody = exchange.getRequestBody().readAllBytes();
        lastTokenRequest = new String(requestBody, StandardCharsets.UTF_8);
        answer(exchange, """
                {"access_token":"social-access","token_type":"bearer","expires_in":3600,"scope":"openid","id_token":"%s"}"""
                .formatted(idToken));
    }

    private void answerKeys(HttpExchange exchange) throws IOException {
        JWKSet publicKeys = new JWKSet(signingKey.toPublicJWK());
        answer(exchange, publicKeys.toString());
    }

    private static void answer(HttpExchange exchange, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
