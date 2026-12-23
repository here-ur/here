package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import ur.here.common.ai.FakeAiReplies;

/**
 * 리포트의 하루 하늘 API(POST /api/report-sky). 응답은 이관 전 Next와 같아야 한다.
 */
class ReportSkyApiTest extends AiApiDbTest {

    private static final String PATH = "/api/report-sky";
    private static final String TWO_DAYS = """
            {"days":[{"date":"2026-12-14","text":"산책해서 좋았어"},{"date":"2026-12-15","text":"그냥 그랬어"}]}""";
    private static final String FAILED = "{\"error\":\"하늘을 고르지 못했어요. 잠시 뒤 다시 시도해 주세요.\"}";

    @Test
    void 날마다_AI가_고른_하늘을_돌려준다() {
        // given
        AI.reply(200, FakeAiReplies.completed("""
                {"days":[{"date":"2026-12-14","sky":"sunny","crisis":false},{"date":"2026-12-15","sky":"none","crisis":false}]}"""));

        // when
        HttpResponse<String> response = post(PATH, TWO_DAYS);

        // then: 고르기 애매한 날(none)은 비워 둔다
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertBody(response, """
                {"days":[{"date":"2026-12-14","sky":"sunny","crisis":false},{"date":"2026-12-15","sky":null,"crisis":false}]}""");
    }

    @Test
    void AI에는_날짜와_그날_한_말만_한_번_보낸다() {
        // given
        AI.reply(200, FakeAiReplies.completed("{\"days\":[]}"));

        // when
        post(PATH, "{\"days\":[{\"date\":\"2026-12-14\",\"text\":\"산책해서 좋았어\"}]}");

        // then
        assertThat(AI.received()).hasSize(1);
        JsonNode sent = JSON_MAPPER.readTree(AI.received().getFirst().getBody());
        assertThat(sent.path("input").get(0).path("content").asString())
                .isEqualTo("[{\"date\":\"2026-12-14\",\"text\":\"산책해서 좋았어\"}]");
    }

    @Test
    void 위기_표현이_있던_날은_AI에_보내지_않고_위기로_표시한다() {
        // given / when
        HttpResponse<String> response = post(PATH, "{\"days\":[{\"date\":\"2026-12-14\",\"text\":\"죽고 싶어\"}]}");

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertBody(response, "{\"days\":[{\"date\":\"2026-12-14\",\"sky\":null,\"crisis\":true}]}");
        assertThat(AI.received()).isEmpty();
    }

    @Test
    void 묻지_않은_날짜와_모르는_하늘과_겹친_답은_버린다() {
        // given
        AI.reply(200, FakeAiReplies.completed("""
                {"days":[{"date":"2026-12-01","sky":"rain","crisis":false},{"date":"2026-12-14","sky":"snow","crisis":false},
                {"date":"2026-12-15","sky":"rain","crisis":false},{"date":"2026-12-15","sky":"wind","crisis":false}]}"""));

        // when
        HttpResponse<String> response = post(PATH, TWO_DAYS);

        // then
        assertBody(response, "{\"days\":[{\"date\":\"2026-12-15\",\"sky\":\"rain\",\"crisis\":false}]}");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"days\":[]}",
            "{\"days\":[{\"date\":\"2026-02-30\",\"text\":\"안녕\"}]}",
            "{\"days\":[{\"date\":\"2026-12-14\",\"text\":\"  \"}]}",
            "{\"days\":[{\"date\":\"2026-12-14\",\"text\":\"가\"},{\"date\":\"2026-12-14\",\"text\":\"나\"}]}"
    })
    void 날짜나_내용이_잘못되면_AI에_보내지_않는다(String body) {
        // given / when
        HttpResponse<String> response = post(PATH, body);

        // then
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(AI.received()).isEmpty();
    }

    @Test
    void 하루에_4000자를_넘으면_받지_않는다() {
        // given
        String longText = "가".repeat(4001);

        // when
        HttpResponse<String> response = post(PATH, "{\"days\":[{\"date\":\"2026-12-14\",\"text\":\"" + longText + "\"}]}");

        // then
        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(AI.received()).isEmpty();
    }

    @Test
    void AI_답의_모양이_다르면_고르지_못했다고_답한다() {
        // given
        AI.reply(200, FakeAiReplies.completed("{\"answer\":\"sunny\"}"));

        // when
        HttpResponse<String> response = post(PATH, TWO_DAYS);

        // then
        assertThat(response.statusCode()).isEqualTo(502);
        assertBody(response, FAILED);
    }

    @Test
    void 동의하지_않은_회원의_말은_AI에_보내지_않는다() {
        // given
        withdrawConsent();

        // when
        HttpResponse<String> response = post(PATH, TWO_DAYS);

        // then
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(AI.received()).isEmpty();
    }

    @Test
    void 로그인하지_않으면_쓸_수_없다() {
        assertThat(postWithoutLogin(PATH, TWO_DAYS).statusCode()).isEqualTo(401);
    }
}
