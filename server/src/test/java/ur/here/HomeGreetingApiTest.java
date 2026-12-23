package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ur.here.common.ai.FakeAiReplies;
import ur.here.home.domain.GreetingDay;

/**
 * 홈 인사말 API(GET /api/home-greeting). 응답은 이관 전 Next와 같아야 한다.
 */
class HomeGreetingApiTest extends AiApiDbTest {

    private static final String PATH = "/api/home-greeting";
    private static final String NO_GREETING = "{\"headline\":null}";
    private static final String SUMMARY = "사용자는 어린 왕자를 읽고 있다.";

    /** 오늘 기억으로 인사하는 회원으로 만든다(회원 ID와 날짜로 정해진다) */
    @Override
    protected UUID newUserId() {
        UUID candidate = UUID.randomUUID();
        while (!GreetingDay.of(candidate, NOW).isMemoryDay()) {
            candidate = UUID.randomUUID();
        }
        return candidate;
    }

    @Test
    void 기억에서_고른_소재로_인사말을_만든다() {
        // given
        UUID memoryId = insertReadyMemory(userId, SUMMARY, NOW);
        AI.reply(200, pickedTopic(memoryId));

        // when
        HttpResponse<String> response = get(PATH);

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertBody(response, "{\"headline\":\"그 어린 왕자,\\n어디까지 읽었어?\"}");
    }

    @Test
    void 기억이_그대로면_홈을_다시_열어도_AI를_다시_부르지_않는다() {
        // given
        UUID memoryId = insertReadyMemory(userId, SUMMARY, NOW);
        AI.reply(200, pickedTopic(memoryId));
        HttpResponse<String> first = get(PATH);

        // when
        HttpResponse<String> second = get(PATH);

        // then
        assertThat(second.body()).isEqualTo(first.body());
        assertThat(AI.received()).hasSize(1);
    }

    @Test
    void 기억이_없으면_인사말이_없다() {
        // given / when
        HttpResponse<String> response = get(PATH);

        // then
        assertBody(response, NO_GREETING);
        assertThat(AI.received()).isEmpty();
    }

    @Test
    void 다른_회원의_기억으로는_인사하지_않는다() {
        // given
        insertReadyMemory(otherUserId, SUMMARY, NOW);

        // when
        HttpResponse<String> response = get(PATH);

        // then
        assertBody(response, NO_GREETING);
        assertThat(AI.received()).isEmpty();
    }

    @Test
    void 민감한_기억은_AI에_보내지_않는다() {
        // given
        insertReadyMemory(userId, "사용자는 병원에 다녀왔다고 말했다.", NOW);

        // when
        HttpResponse<String> response = get(PATH);

        // then
        assertBody(response, NO_GREETING);
        assertThat(AI.received()).isEmpty();
    }

    @Test
    void AI가_실패하면_오류_대신_인사말_없이_답한다() {
        // given
        insertReadyMemory(userId, SUMMARY, NOW);
        AI.reply(500, "{}");

        // when
        HttpResponse<String> response = get(PATH);

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertBody(response, NO_GREETING);
    }

    @Test
    void 동의하지_않은_회원은_인사말을_받을_수_없다() {
        // given
        withdrawConsent();

        // when / then
        assertThat(get(PATH).statusCode()).isEqualTo(403);
    }

    @Test
    void 로그인하지_않으면_인사말을_받을_수_없다() {
        assertThat(getWithoutLogin(PATH).statusCode()).isEqualTo(401);
    }

    private static String pickedTopic(UUID memoryId) {
        Map<String, String> answer = Map.of(
                "memory_id", memoryId.toString(),
                "topic", "어린 왕자",
                "category", "book",
                "context", "ongoing",
                "evidence", SUMMARY);
        return FakeAiReplies.completed(JSON_MAPPER.writeValueAsString(answer));
    }
}
