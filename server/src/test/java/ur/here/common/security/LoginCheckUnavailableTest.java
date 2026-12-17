package ur.here.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

/**
 * 공개 키를 받아 오지 못할 때(Supabase 장애 등)는 토큰 탓이 아니므로 다시 로그인시키지 않고 503으로 답한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        // 닫혀 있는 포트: 연결이 바로 거절된다
        "HERE_AUTH_ISSUER=http://127.0.0.1:1/auth/v1",
        "HERE_DB_URL=jdbc:postgresql://127.0.0.1:1/none",
        "management.health.db.enabled=false"})
class LoginCheckUnavailableTest {

    @Autowired
    private Environment environment;

    @Test
    void 공개_키를_받아_오지_못하면_503으로_답한다() throws Exception {
        // given
        String token = TestTokens.issuedBy("http://127.0.0.1:1/auth/v1").validFor(UUID.randomUUID());
        String port = environment.getProperty("local.server.port");
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/anything"))
                .header("Authorization", "Bearer " + token).GET().build();

        // when
        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(response.body()).isEqualTo("{\"error\":\"로그인 상태를 확인하지 못했어요. 잠시 뒤 다시 시도해 주세요.\"}");
    }
}
