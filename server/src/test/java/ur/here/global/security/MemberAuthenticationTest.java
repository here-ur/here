package ur.here.global.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import ur.here.member.domain.InMemoryMemberRepository;
import ur.here.member.domain.Member;

/**
 * 로그인 확인이 Next의 requireMember와 같은 상태 코드·문구로 답하는지 확인한다.
 * 공개 키는 로컬 Fake 서버가, 회원 상태는 인메모리 Fake가 맡는다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"HERE_DB_URL=jdbc:postgresql://127.0.0.1:1/none", "management.health.db.enabled=false"})
@Import({MemberAuthenticationTest.Fakes.class, MemberAuthenticationTest.MeController.class})
class MemberAuthenticationTest {

    private static final FakeAuthServer AUTH = FakeAuthServer.start();
    private static final TestTokens TOKENS = TestTokens.issuedBy(AUTH.baseUrl() + "/auth/v1");

    static {
        AUTH.serve(TOKENS.publicJwks());
    }

    @DynamicPropertySource
    static void issuer(DynamicPropertyRegistry registry) {
        registry.add("HERE_AUTH_ISSUER", () -> AUTH.baseUrl() + "/auth/v1");
    }

    @AfterAll
    static void stopAuth() {
        AUTH.close();
    }

    @Autowired
    private Environment environment;

    @Autowired
    private InMemoryMemberRepository members;

    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        members.clear();
    }

    @Test
    void 회원의_올바른_토큰이면_회원_ID와_함께_통과한다() throws Exception {
        // given
        members.save(Member.of(userId));

        // when
        HttpResponse<String> response = get("Bearer " + TOKENS.validFor(userId));

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("{\"userId\":\"" + userId + "\"}");
    }

    @Test
    void 실제_Supabase처럼_대상이_문자열_하나여도_통과한다() throws Exception {
        // given: Supabase 토큰의 aud는 배열이 아니라 "authenticated" 문자열이다
        members.save(Member.of(userId));
        String token = TOKENS.sign(c -> c.subject(userId.toString()).claim("aud", "authenticated"));

        // when
        HttpResponse<String> response = get("Bearer " + token);

        // then
        assertThat(response.statusCode()).isEqualTo(200);
    }

    @Test
    void 토큰이_없으면_로그인이_필요하다고_답한다() throws Exception {
        // given / when
        HttpResponse<String> response = get(null);

        // then
        assertError(response, 401, "로그인이 필요해요.");
    }

    @Test
    void Bearer_형식이_아니면_로그인이_필요하다고_답한다() throws Exception {
        // given / when
        HttpResponse<String> response = get("Token " + TOKENS.validFor(userId));

        // then
        assertError(response, 401, "로그인이 필요해요.");
    }

    @Test
    void 토큰이_8192자를_넘으면_로그인이_필요하다고_답한다() throws Exception {
        // given
        String tooLong = "a".repeat(HereBearerTokenResolver.MAX_TOKEN_LENGTH + 1);

        // when
        HttpResponse<String> response = get("Bearer " + tooLong);

        // then
        assertError(response, 401, "로그인이 필요해요.");
    }

    @Test
    void 다른_키로_서명한_토큰은_만료로_답한다() throws Exception {
        // given
        members.save(Member.of(userId));

        // when
        HttpResponse<String> response = get("Bearer " + TOKENS.withForeignKey().validFor(userId));

        // then
        assertError(response, 401, "로그인이 만료됐어요. 다시 로그인해 주세요.");
    }

    @Test
    void 만료된_토큰은_만료로_답한다() throws Exception {
        // given
        members.save(Member.of(userId));
        String expired = TOKENS.sign(c -> c.subject(userId.toString())
                .issueTime(Date.from(Instant.now().minusSeconds(7200)))
                .expirationTime(Date.from(Instant.now().minusSeconds(3600))));

        // when
        HttpResponse<String> response = get("Bearer " + expired);

        // then
        assertError(response, 401, "로그인이 만료됐어요. 다시 로그인해 주세요.");
    }

    @Test
    void 발급자가_다른_토큰은_만료로_답한다() throws Exception {
        // given
        members.save(Member.of(userId));
        String otherIssuer = TOKENS.sign(c -> c.subject(userId.toString()).issuer("https://other.supabase.co/auth/v1"));

        // when
        HttpResponse<String> response = get("Bearer " + otherIssuer);

        // then
        assertError(response, 401, "로그인이 만료됐어요. 다시 로그인해 주세요.");
    }

    @Test
    void 로그인하지_않은_사용자용_토큰은_만료로_답한다() throws Exception {
        // given: Supabase의 anon 토큰처럼 대상(aud)이 authenticated가 아님
        members.save(Member.of(userId));
        String anon = TOKENS.sign(c -> c.subject(userId.toString()).audience("anon"));

        // when
        HttpResponse<String> response = get("Bearer " + anon);

        // then
        assertError(response, 401, "로그인이 만료됐어요. 다시 로그인해 주세요.");
    }

    @Test
    void HS256으로_바꿔치기한_토큰은_만료로_답한다() throws Exception {
        // given
        members.save(Member.of(userId));

        // when
        HttpResponse<String> response = get("Bearer " + TOKENS.hs256For(userId));

        // then
        assertError(response, 401, "로그인이 만료됐어요. 다시 로그인해 주세요.");
    }

    @Test
    void 서명이_없는_토큰은_만료로_답한다() throws Exception {
        // given
        members.save(Member.of(userId));

        // when
        HttpResponse<String> response = get("Bearer " + TOKENS.unsignedFor(userId));

        // then
        assertError(response, 401, "로그인이 만료됐어요. 다시 로그인해 주세요.");
    }

    @Test
    void 회원_ID가_UUID가_아니면_만료로_답한다() throws Exception {
        // given / when
        HttpResponse<String> response = get("Bearer " + TOKENS.sign(c -> c.subject("not-a-uuid")));

        // then
        assertError(response, 401, "로그인이 만료됐어요. 다시 로그인해 주세요.");
    }

    @Test
    void 회원가입을_마치지_않았으면_가입하라고_답한다() throws Exception {
        // given: 토큰은 맞지만 members 행이 없음

        // when
        HttpResponse<String> response = get("Bearer " + TOKENS.validFor(userId));

        // then
        assertError(response, 403, "회원가입을 완료한 뒤 이용해 주세요.");
    }

    @Test
    void 탈퇴한_회원은_토큰이_남아_있어도_막는다() throws Exception {
        // given
        Member member = Member.of(userId);
        member.withdraw(Instant.now());
        members.save(member);

        // when
        HttpResponse<String> response = get("Bearer " + TOKENS.validFor(userId));

        // then
        assertError(response, 403, "탈퇴한 계정이에요.");
    }

    @Test
    void 회원_상태를_확인하지_못하면_503으로_답한다() throws Exception {
        // given
        members.failNextLookups(true);

        // when
        HttpResponse<String> response = get("Bearer " + TOKENS.validFor(userId));

        // then
        assertError(response, 503, "계정 상태를 확인하지 못했어요.");
    }

    @Test
    void 로그인한_회원이_없는_경로를_부르면_404로_답한다() throws Exception {
        // given
        members.save(Member.of(userId));

        // when
        HttpResponse<String> response = send("/api/nothing-here", "Bearer " + TOKENS.validFor(userId));

        // then
        assertError(response, 404, "찾을 수 없는 요청이에요.");
    }

    @Test
    void 크론_작업용_경로는_회원_토큰으로도_열리지_않는다() throws Exception {
        // given: 회원 조회가 실패하는 상황이어도 403이어야 한다(이 경로는 회원 조회를 하지 않음)
        members.failNextLookups(true);

        // when
        HttpResponse<String> response = send("/api/internal/voice-watch", "Bearer " + TOKENS.validFor(userId));

        // then
        assertError(response, 403, "접근할 수 없어요.");
    }

    private HttpResponse<String> get(String authorization) throws Exception {
        return send("/api/test/me", authorization);
    }

    private HttpResponse<String> send(String path, String authorization) throws Exception {
        String port = environment.getProperty("local.server.port");
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static void assertError(HttpResponse<String> response, int status, String message) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.body()).isEqualTo("{\"error\":\"" + message + "\"}");
        assertThat(response.headers().firstValue("Cache-Control")).hasValue("no-store");
    }

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        InMemoryMemberRepository inMemoryMemberRepository() {
            return new InMemoryMemberRepository();
        }
    }

    @RestController
    static class MeController {

        @GetMapping("/api/test/me")
        Map<String, String> me(AuthenticatedMember member) {
            return Map.of("userId", member.getUserId().toString());
        }
    }
}
