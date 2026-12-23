package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * 기억 기능이 꺼진 서버(기본값)의 기억·대화 기록·편지 API.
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

    @Test
    void 기억_기능이_꺼져_있으면_동의와_기억을_바꿀_수_없다() {
        // given / when
        HttpResponse<String> consent = post("/api/memory-consent", "{}");
        HttpResponse<String> withdrawal = delete("/api/memory-consent");
        HttpResponse<String> memory = delete("/api/memories/" + UUID.randomUUID());

        // then
        for (HttpResponse<String> response : List.of(consent, withdrawal, memory)) {
            assertThat(response.statusCode()).isEqualTo(503);
            assertBody(response, "{\"error\":\"기억 기능이 아직 열리지 않았어요.\"}");
        }
    }

    @Test
    void 기억_기능이_꺼져_있으면_대화와_활동을_저장하지_않는다() {
        // given / when
        HttpResponse<String> conversation = post("/api/conversations", "{}");
        HttpResponse<String> activity = post("/api/activity", "{}");
        HttpResponse<String> savedActivity = get("/api/activity");

        // then
        for (HttpResponse<String> response : List.of(conversation, activity, savedActivity)) {
            assertThat(response.statusCode()).isEqualTo(404);
        }
    }

    @Test
    void 기억_기능이_꺼져_있으면_홈_인사는_인사말_없이_답한다() {
        // given / when
        HttpResponse<String> greeting = get("/api/home-greeting");

        // then
        assertThat(greeting.statusCode()).isEqualTo(200);
        assertBody(greeting, "{\"headline\":null}");
    }

    @Test
    void 편지는_준비_중이라_로그인과_상관없이_404로_답한다() {
        // given / when
        HttpResponse<String> member = post("/api/report-letter", "{}");
        HttpResponse<String> withoutLogin = postWithoutLogin("/api/report-letter", "{}");

        // then
        for (HttpResponse<String> response : List.of(member, withoutLogin)) {
            assertThat(response.statusCode()).isEqualTo(404);
            assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
            assertBody(response, "{\"error\":\"편지 기능은 준비 중이에요.\"}");
        }
    }

    @Test
    void AI_키가_없으면_위기_여부와_함께_답할_수_없다고_알려_준다() {
        // given
        String body = "{\"messages\":[{\"role\":\"user\",\"content\":\"죽고 싶어\"}]}";

        // when
        HttpResponse<String> response = post("/api/chat", body);

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertBody(response, "{\"error\":\"채팅 연결이 아직 설정되지 않았어요.\",\"crisis\":true,\"suggest\":false}");
    }
}
