package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.util.UriComponentsBuilder;
import ur.here.auth.fake.FakeSocialProvider;
import ur.here.common.fake.FakeClock;

/**
 * 카카오·구글 로그인(/api/auth/login, /api/auth/callback). 카카오·구글은 로컬 가짜 서버로 바꿔 끝까지 돌려 본다.
 */
class SocialLoginApiTest extends ApiDbTest {

    private static final String APP = "https://app.here.test";
    private static final String KAKAO_NUMBER = "1234567890";
    private static final FakeSocialProvider SOCIAL_PROVIDER = FakeSocialProvider.start();

    @DynamicPropertySource
    static void loginProperties(DynamicPropertyRegistry registry) {
        registry.add("here.auth.signing-key", SocialLoginApiTest::newSigningKey);
        registry.add("here.web.allowed-origins", () -> APP);
        registry.add("here.login.enabled", () -> "true");
        registry.add("here.login.api-origin", () -> "https://api.here.test");
        for (String provider : List.of("kakao", "google")) {
            String prefix = "here.login." + provider;
            registry.add(prefix + ".client-id", () -> provider + "-app");
            registry.add(prefix + ".client-secret", () -> provider + "-secret");
            registry.add(prefix + ".issuer", () -> FakeSocialProvider.ISSUER);
            registry.add(prefix + ".token-uri", () -> SOCIAL_PROVIDER.baseUrl() + "/token");
            registry.add(prefix + ".jwk-set-uri", () -> SOCIAL_PROVIDER.baseUrl() + "/jwks");
        }
    }

    private static String newSigningKey() {
        try {
            return new ECKeyGenerator(Curve.P_256).keyID("here-test").generate().toJSONString();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    @Autowired
    private Clock clock;

    @LocalServerPort
    private int port;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    /** 토큰의 만료는 실제 시각으로 확인한다. 분도 함께 바꿔 앞 테스트의 요청 횟수를 비운다 */
    @BeforeEach
    void setClockToNow() {
        FakeClock fakeClock = (FakeClock) clock;
        Duration behind = Duration.between(fakeClock.instant(), Instant.now());
        fakeClock.advance(behind);
    }

    // ── 시작

    @Test
    void 카카오로_시작하면_지금_쓰는_앱으로_최소한의_정보만_요청한다() throws Exception {
        // given / when
        HttpResponse<String> response = get("/api/auth/login/kakao", "");

        // then
        URI location = locationOf(response);
        Map<String, String> query = queryOf(location);
        assertThat(location.getHost()).isEqualTo("kauth.kakao.com");
        assertThat(query).containsEntry("client_id", "kakao-app")
                .containsEntry("redirect_uri", "https://api.here.test/api/auth/callback/kakao")
                .containsEntry("scope", "openid")
                .containsEntry("code_challenge_method", "S256")
                .containsKeys("state", "nonce", "code_challenge");
    }

    @Test
    void 시작할_때_만든_값은_자바스크립트가_못_읽는_10분짜리_쿠키에만_둔다() throws Exception {
        // given / when
        HttpResponse<String> response = get("/api/auth/login/google", "");

        // then
        assertThat(cookieHeader(response, "__Host-here_login"))
                .contains("HttpOnly", "Secure", "SameSite=Lax", "Path=/;", "Max-Age=600");
    }

    @Test
    void 카카오와_구글이_아닌_로그인_주소는_막는다() throws Exception {
        // given / when
        HttpResponse<String> response = get("/api/auth/login/naver", "");

        // then
        assertThat(response.statusCode()).isEqualTo(401);
    }

    // ── 로그인

    @Test
    void 기존_카카오_회원은_같은_회원으로_이어진다() throws Exception {
        // given
        connect(userId, "kakao", KAKAO_NUMBER);

        // when
        HttpResponse<String> loggedIn = login("kakao", KAKAO_NUMBER);

        // then
        assertThat(locationOf(loggedIn)).hasToString(APP + "/");
        assertThat(sessionOwners()).containsExactly(userId);
        assertThat(memberStatusWith(loggedIn)).isEqualTo("member");
    }

    @Test
    void 처음_온_사람은_계정을_만들고_가입할_수_있다() throws Exception {
        // given / when
        HttpResponse<String> loggedIn = login("google", "google-new");

        // then
        assertThat(memberStatusWith(loggedIn)).isEqualTo("not_registered");
        UUID newUserId = sessionOwners().getFirst();
        assertThat(newUserId).isNotIn(userId, otherUserId);
        assertThat(ADMIN.sql("select provider_id from auth.identities where user_id = :u").param("u", newUserId)
                .query(String.class).list()).containsExactly("google-new");
    }

    @Test
    void 코드를_바꿀_때_비밀값과_PKCE_확인값을_함께_보낸다() throws Exception {
        // given / when
        login("kakao", KAKAO_NUMBER);

        // then
        assertThat(SOCIAL_PROVIDER.lastTokenRequest())
                .contains("client_secret=kakao-secret", "code_verifier=", "code=test-code");
    }

    @Test
    void 탈퇴가_확정된_계정은_로그인시키지_않는다() throws Exception {
        // given
        connect(userId, "kakao", KAKAO_NUMBER);
        ADMIN.sql("update auth.users set banned_until = now() + interval '1 year' where id = :u").param("u", userId).update();

        // when
        HttpResponse<String> response = login("kakao", KAKAO_NUMBER);

        // then
        assertThat(locationOf(response)).hasToString(APP + "/auth/callback?login=withdrawn");
        assertThat(sessionOwners()).isEmpty();
    }

    // ── 막아야 하는 요청

    @Test
    void 다른_곳에서_시작한_로그인은_거절한다() throws Exception {
        // given: 쿠키의 state와 주소의 state가 다르다
        HttpResponse<String> started = get("/api/auth/login/kakao", "");
        String cookie = cookiePair(started, "__Host-here_login");

        // when
        HttpResponse<String> response = get("/api/auth/callback/kakao?code=test-code&state=other", cookie);

        // then
        assertThat(locationOf(response)).hasToString(APP + "/auth/callback?login=failed");
        assertThat(sessionOwners()).isEmpty();
    }

    @Test
    void 쿠키_없이_돌아오면_거절한다() throws Exception {
        // given
        HttpResponse<String> started = get("/api/auth/login/kakao", "");
        String state = queryOf(locationOf(started)).get("state");

        // when
        HttpResponse<String> response = get("/api/auth/callback/kakao?code=test-code&state=" + state, "");

        // then
        assertThat(locationOf(response)).hasToString(APP + "/auth/callback?login=failed");
    }

    @Test
    void 다른_로그인에서_받은_ID_토큰은_거절한다() throws Exception {
        // given
        HttpResponse<String> started = get("/api/auth/login/kakao", "");
        SOCIAL_PROVIDER.signIn(KAKAO_NUMBER, "kakao-app", "other-nonce");

        // when
        HttpResponse<String> response = comeBack("kakao", started);

        // then
        assertThat(locationOf(response)).hasToString(APP + "/auth/callback?login=failed");
    }

    @Test
    void 다른_앱에_발급된_ID_토큰은_거절한다() throws Exception {
        // given
        HttpResponse<String> started = get("/api/auth/login/kakao", "");
        String nonce = queryOf(locationOf(started)).get("nonce");
        SOCIAL_PROVIDER.signIn(KAKAO_NUMBER, "other-app", nonce);

        // when
        HttpResponse<String> response = comeBack("kakao", started);

        // then
        assertThat(locationOf(response)).hasToString(APP + "/auth/callback?login=failed");
    }

    @Test
    void 카카오_화면에서_취소하면_취소했다고_알리고_시작_쿠키를_지운다() throws Exception {
        // given
        HttpResponse<String> started = get("/api/auth/login/kakao", "");
        String state = queryOf(locationOf(started)).get("state");
        String cookie = cookiePair(started, "__Host-here_login");

        // when
        HttpResponse<String> response = get("/api/auth/callback/kakao?error=access_denied&state=" + state, cookie);

        // then
        assertThat(locationOf(response)).hasToString(APP + "/auth/callback?login=cancelled");
        assertThat(cookieHeader(response, "__Host-here_login")).contains("Max-Age=0");
    }

    @Test
    void 한_IP에서_너무_많이_요청하면_막고_다른_IP는_그대로_둔다() throws Exception {
        // given
        for (int i = 0; i < 60; i++) {
            getFrom("203.0.113.1", "/api/auth/login/kakao");
        }

        // when
        HttpResponse<String> blocked = getFrom("203.0.113.1", "/api/auth/login/kakao");
        HttpResponse<String> other = getFrom("203.0.113.2", "/api/auth/login/kakao");

        // then
        assertThat(locationOf(blocked)).hasToString(APP + "/auth/callback?login=failed");
        assertThat(locationOf(other).getHost()).isEqualTo("kauth.kakao.com");
    }

    private HttpResponse<String> login(String provider, String providerId) throws Exception {
        HttpResponse<String> started = get("/api/auth/login/" + provider, "");
        String nonce = queryOf(locationOf(started)).get("nonce");
        SOCIAL_PROVIDER.signIn(providerId, provider + "-app", nonce);
        return comeBack(provider, started);
    }

    private HttpResponse<String> comeBack(String provider, HttpResponse<String> started) throws Exception {
        String state = queryOf(locationOf(started)).get("state");
        String cookie = cookiePair(started, "__Host-here_login");
        return get("/api/auth/callback/" + provider + "?code=test-code&state=" + state, cookie);
    }

    /** 로그인하고 받은 쿠키로 토큰을 받아 회원 상태를 물어본다(앱이 하는 순서) */
    private String memberStatusWith(HttpResponse<String> loggedIn) throws Exception {
        HttpRequest refresh = HttpRequest.newBuilder(uri("/api/auth/refresh"))
                .header("Cookie", cookiePair(loggedIn, "here_refresh"))
                .POST(HttpRequest.BodyPublishers.noBody()).build();
        String accessToken = JSON_MAPPER.readTree(send(refresh).body()).get("accessToken").asString();
        HttpRequest member = HttpRequest.newBuilder(uri("/api/member"))
                .header("Authorization", "Bearer " + accessToken).build();
        return JSON_MAPPER.readTree(send(member).body()).get("status").asString();
    }

    private void connect(UUID owner, String provider, String providerId) {
        ADMIN.sql("insert into auth.identities (user_id, provider, provider_id) values (:u, :p, :id)")
                .param("u", owner).param("p", provider).param("id", providerId).update();
    }

    private List<UUID> sessionOwners() {
        return ADMIN.sql("select user_id from public.login_sessions").query(UUID.class).list();
    }

    private HttpResponse<String> get(String path, String cookie) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
        if (!cookie.isEmpty()) {
            request.header("Cookie", cookie);
        }
        return send(request.build());
    }

    private HttpResponse<String> getFrom(String ip, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri(path)).header("CF-Connecting-IP", ip).build();
        return send(request);
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private static URI locationOf(HttpResponse<String> response) {
        String location = response.headers().firstValue("Location").orElseThrow();
        return URI.create(location);
    }

    private static Map<String, String> queryOf(URI uri) {
        return UriComponentsBuilder.fromUri(uri).build().getQueryParams().toSingleValueMap();
    }

    private static String cookieHeader(HttpResponse<String> response, String name) {
        return response.headers().allValues("Set-Cookie").stream()
                .filter(cookie -> cookie.startsWith(name + "="))
                .findFirst().orElseThrow();
    }

    private static String cookiePair(HttpResponse<String> response, String name) {
        String cookie = cookieHeader(response, name);
        return cookie.substring(0, cookie.indexOf(';'));
    }
}
