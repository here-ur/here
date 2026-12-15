package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "HERE_AUTH_ISSUER=http://127.0.0.1:1/auth/v1",
        "HERE_DB_URL=jdbc:postgresql://127.0.0.1:1/none",
        "management.health.db.enabled=false"})
class HereApiApplicationTests {

    @Autowired
    private Environment environment;

    private HttpResponse<String> get(String path) throws Exception {
        String port = environment.getProperty("local.server.port");
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void 헬스_체크는_UP만_돌려주고_세부_정보는_숨긴다() throws Exception {
        // given / when
        HttpResponse<String> response = get("/actuator/health");

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("{\"groups\":[\"liveness\",\"readiness\"],\"status\":\"UP\"}");
    }

    @Test
    void 헬스_체크_외의_관리_기능은_열려_있지_않다() throws Exception {
        // given / when
        HttpResponse<String> response = get("/actuator/env");

        // then
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).isEqualTo("{\"error\":\"로그인이 필요해요.\"}");
    }

    @Test
    void 로그인하지_않으면_없는_경로도_로그인부터_요구한다() throws Exception {
        // given / when: 기본 거부라 경로가 있는지 없는지 알려 주지 않는다
        HttpResponse<String> response = get("/api/nothing-here");

        // then
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).isEqualTo("{\"error\":\"로그인이 필요해요.\"}");
    }
}
