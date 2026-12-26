package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.SignedJWT;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import ur.here.auth.controller.port.LoginSessionService;
import ur.here.auth.domain.RefreshTokenSecret;
import ur.here.common.fake.FakeClock;

/**
 * 로그인 유지 API(/api/auth/refresh, /logout). 우리 키로 서명하는 설정으로 띄운다.
 * 토큰의 만료는 실제 시각으로 확인하므로, 멈춘 시계를 테스트마다 지금으로 맞춘다.
 */
class LoginSessionApiTest extends ApiDbTest {

    private static final String REFRESH = "/api/auth/refresh";
    private static final String LOGOUT = "/api/auth/logout";
    private static final String APP_ORIGIN = "https://app.here.test";

    @DynamicPropertySource
    static void loginProperties(DynamicPropertyRegistry registry) {
        registry.add("here.auth.signing-key", LoginSessionApiTest::newSigningKey);
        registry.add("here.web.allowed-origins", () -> APP_ORIGIN);
    }

    private static String newSigningKey() {
        try {
            ECKey key = new ECKeyGenerator(Curve.P_256).keyID("here-test").generate();
            return key.toJSONString();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    @Autowired
    private LoginSessionService loginSessionService;

    @Autowired
    private Clock clock;

    @LocalServerPort
    private int port;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeEach
    void setClockToNow() {
        FakeClock fakeClock = (FakeClock) clock;
        Duration behind = Duration.between(fakeClock.instant(), Instant.now());
        fakeClock.advance(behind);
    }

    // ── 갱신

    @Test
    void 갱신해서_받은_토큰으로_회원_API를_부를_수_있다() throws Exception {
        // given
        RefreshTokenSecret refreshToken = login(userId);

        // when
        HttpResponse<String> refreshed = postWithCookie(REFRESH, refreshToken.getText());
        HttpResponse<String> member = getMember(accessTokenIn(refreshed));

        // then
        assertThat(refreshed.statusCode()).isEqualTo(200);
        assertThat(refreshed.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(member.statusCode()).isEqualTo(200);
    }

    @Test
    void 토큰에는_회원_ID와_세션_ID만_담는다() throws Exception {
        // given
        RefreshTokenSecret refreshToken = login(userId);

        // when
        HttpResponse<String> refreshed = postWithCookie(REFRESH, refreshToken.getText());

        // then
        SignedJWT accessToken = SignedJWT.parse(accessTokenIn(refreshed));
        assertThat(accessToken.getJWTClaimsSet().getSubject()).isEqualTo(userId.toString());
        assertThat(accessToken.getJWTClaimsSet().getClaims().keySet())
                .containsExactlyInAnyOrder("iss", "aud", "sub", "sid", "iat", "exp");
    }

    @Test
    void refresh_token은_자바스크립트가_읽지_못하는_쿠키로만_준다() throws Exception {
        // given
        RefreshTokenSecret refreshToken = login(userId);

        // when
        HttpResponse<String> refreshed = postWithCookie(REFRESH, refreshToken.getText());

        // then
        String cookie = refreshed.headers().firstValue("Set-Cookie").orElseThrow();
        assertThat(cookie).contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api/auth", "Max-Age=5184000");
        assertThat(refreshed.body()).doesNotContain(tokenIn(cookie));
    }

    @Test
    void 쿠키가_없으면_로그인이_필요하다고_답한다() {
        // given / when
        HttpResponse<String> response = postWithoutLogin(REFRESH, "");

        // then
        assertThat(response.statusCode()).isEqualTo(401);
        assertBody(response, "{\"error\":\"로그인이 필요해요.\"}");
    }

    @Test
    void 이미_쓴_토큰이_늦게_다시_오면_세션을_끊은_것이_DB에_남는다() throws Exception {
        // given
        RefreshTokenSecret refreshToken = login(userId);
        postWithCookie(REFRESH, refreshToken.getText());
        ADMIN.sql("update public.refresh_tokens set used_at = used_at - interval '11 seconds' where used_at is not null")
                .update();

        // when
        HttpResponse<String> replayed = postWithCookie(REFRESH, refreshToken.getText());

        // then
        assertThat(replayed.statusCode()).isEqualTo(401);
        assertThat(activeSessionsOf(userId)).isZero();
    }

    @Test
    void 두_탭이_동시에_갱신해도_둘_다_된다() {
        // given
        RefreshTokenSecret refreshToken = login(userId);
        HttpRequest request = requestWithCookie(REFRESH, refreshToken.getText()).build();

        // when
        CompletableFuture<HttpResponse<String>> firstTab = sendAsync(request);
        CompletableFuture<HttpResponse<String>> secondTab = sendAsync(request);

        // then
        assertThat(firstTab.join().statusCode()).isEqualTo(200);
        assertThat(secondTab.join().statusCode()).isEqualTo(200);
    }

    @Test
    void DB_장애면_503으로_답하고_쿠키를_지우지_않는다() throws Exception {
        // given
        RefreshTokenSecret refreshToken = login(userId);
        ADMIN.sql("alter table public.refresh_tokens rename to missing_table").update();

        // when
        HttpResponse<String> response;
        try {
            response = postWithCookie(REFRESH, refreshToken.getText());
        } finally {
            ADMIN.sql("alter table public.missing_table rename to refresh_tokens").update();
        }

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(response.headers().firstValue("Set-Cookie")).isEmpty();
    }

    // ── 로그아웃

    @Test
    void 로그아웃하면_쿠키가_지워지고_그_토큰으로_갱신할_수_없다() throws Exception {
        // given
        RefreshTokenSecret refreshToken = login(userId);

        // when
        HttpResponse<String> loggedOut = postWithCookie(LOGOUT, refreshToken.getText());
        HttpResponse<String> refreshed = postWithCookie(REFRESH, refreshToken.getText());

        // then
        assertThat(loggedOut.statusCode()).isEqualTo(204);
        assertThat(loggedOut.headers().firstValue("Set-Cookie").orElseThrow()).contains("Max-Age=0");
        assertThat(refreshed.statusCode()).isEqualTo(401);
    }

    @Test
    void 로그아웃해도_다른_회원의_로그인은_그대로다() throws Exception {
        // given
        RefreshTokenSecret mine = login(userId);
        login(otherUserId);

        // when
        postWithCookie(LOGOUT, mine.getText());

        // then
        assertThat(activeSessionsOf(userId)).isZero();
        assertThat(activeSessionsOf(otherUserId)).isEqualTo(1);
    }

    @Test
    void 탈퇴하면_모든_기기에서_로그아웃되고_다른_회원은_그대로다() throws Exception {
        // given
        RefreshTokenSecret phone = login(userId);
        RefreshTokenSecret laptop = login(userId);
        login(otherUserId);
        String accessToken = accessTokenIn(postWithCookie(REFRESH, phone.getText()));

        // when
        HttpRequest request = HttpRequest.newBuilder(uri("/api/member"))
                .header("Authorization", "Bearer " + accessToken)
                .DELETE().build();
        HttpResponse<String> withdrawn = send(request);

        // then
        assertThat(withdrawn.statusCode()).isEqualTo(204);
        assertThat(postWithCookie(REFRESH, laptop.getText()).statusCode()).isEqualTo(401);
        assertThat(activeSessionsOf(userId)).isZero();
        assertThat(activeSessionsOf(otherUserId)).isEqualTo(1);
    }

    // ── 정리

    @Test
    void 만료되거나_끊긴_세션만_토큰과_함께_지운다() {
        // given
        login(userId);
        RefreshTokenSecret loggedOut = login(userId);
        loginSessionService.logout(loggedOut);
        login(otherUserId);
        ADMIN.sql("update public.login_sessions set expires_at = now() - interval '1 day' where user_id = :u")
                .param("u", otherUserId).update();

        // when
        int deleted = loginSessionService.deleteEndedSessions();

        // then
        assertThat(deleted).isEqualTo(2);
        assertThat(activeSessionsOf(userId)).isEqualTo(1);
        assertThat(ADMIN.sql("select count(*) from public.refresh_tokens").query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void 쓴_지_60일이_지난_토큰은_지우고_로그인은_유지한다() throws Exception {
        // given
        RefreshTokenSecret refreshToken = login(userId);
        postWithCookie(REFRESH, refreshToken.getText());
        ADMIN.sql("update public.refresh_tokens set used_at = used_at - interval '61 days' where used_at is not null")
                .update();

        // when
        loginSessionService.deleteEndedSessions();

        // then
        assertThat(activeSessionsOf(userId)).isEqualTo(1);
        assertThat(ADMIN.sql("select count(*) from public.refresh_tokens").query(Integer.class).single()).isEqualTo(1);
    }

    // ── 부를 수 있는 화면 주소

    @Test
    void 우리_화면에서는_쿠키와_함께_부를_수_있다() throws Exception {
        // given
        RefreshTokenSecret refreshToken = login(userId);
        HttpRequest request = requestWithCookie(REFRESH, refreshToken.getText()).header("Origin", APP_ORIGIN).build();

        // when
        HttpResponse<String> response = send(request);

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).contains(APP_ORIGIN);
        assertThat(response.headers().firstValue("Access-Control-Allow-Credentials")).contains("true");
    }

    @Test
    void 다른_사이트에서_부르면_막고_세션도_그대로_둔다() throws Exception {
        // given
        RefreshTokenSecret refreshToken = login(userId);
        HttpRequest request = requestWithCookie(LOGOUT, refreshToken.getText())
                .header("Origin", "https://evil.test").build();

        // when
        HttpResponse<String> response = send(request);

        // then
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(activeSessionsOf(userId)).isEqualTo(1);
    }

    @Test
    void 로그인_전의_사전_확인_요청도_우리_화면이면_통과한다() throws Exception {
        // given
        HttpRequest request = HttpRequest.newBuilder(uri("/api/chat"))
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", APP_ORIGIN)
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization,content-type,x-here-history")
                .build();

        // when
        HttpResponse<String> response = send(request);

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).contains(APP_ORIGIN);
    }

    private RefreshTokenSecret login(UUID owner) {
        return loginSessionService.start(owner).getRefreshToken();
    }

    private int activeSessionsOf(UUID owner) {
        return ADMIN.sql("select count(*) from public.login_sessions where user_id = :u and revoked_at is null")
                .param("u", owner).query(Integer.class).single();
    }

    private HttpResponse<String> postWithCookie(String path, String refreshToken) throws Exception {
        return send(requestWithCookie(path, refreshToken).build());
    }

    private HttpRequest.Builder requestWithCookie(String path, String refreshToken) {
        return HttpRequest.newBuilder(uri(path))
                .header("Cookie", "here_refresh=" + refreshToken)
                .POST(HttpRequest.BodyPublishers.noBody());
    }

    private HttpResponse<String> getMember(String accessToken) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri("/api/member"))
                .header("Authorization", "Bearer " + accessToken).build();
        return send(request);
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private CompletableFuture<HttpResponse<String>> sendAsync(HttpRequest request) {
        return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private static String accessTokenIn(HttpResponse<String> response) {
        return JSON_MAPPER.readTree(response.body()).get("accessToken").asString();
    }

    private static String tokenIn(String cookie) {
        int start = cookie.indexOf('=') + 1;
        return cookie.substring(start, cookie.indexOf(';'));
    }
}
