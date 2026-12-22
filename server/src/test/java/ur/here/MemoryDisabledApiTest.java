package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;

/**
 * 기억 기능이 꺼진 서버(기본값)의 기억·대화 기록 조회 API.
 */
class MemoryDisabledApiTest extends ApiDbTest {

    @Test
    void 기억_기능이_꺼져_있으면_동의를_묻지_않는다() {
        // given / when
        HttpResponse<String> response = get("/api/memory-consent");

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertBody(response, "{\"required\":false}");
    }

    @Test
    void 기억_기능이_꺼져_있으면_빈_기억_목록을_준다() {
        // given / when
        HttpResponse<String> response = get("/api/memories");

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertBody(response, "{\"enabled\":false,\"available\":false,\"memories\":[]}");
    }

    @Test
    void 기억_기능이_꺼져_있으면_대화_기록을_쓸_수_없다고_알려_준다() {
        // given / when
        HttpResponse<String> response = get("/api/conversations");

        // then
        assertThat(response.statusCode()).isEqualTo(404);
        assertBody(response, "{\"error\":\"대화 기록을 아직 사용할 수 없어요.\",\"code\":\"conversation_disabled\"}");
    }
}
