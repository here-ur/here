package ur.here.home.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import ur.here.home.domain.dto.GreetingMemory;

/**
 * 홈 인사말 규칙. 예시는 이관 전 테스트(home-greeting.test.ts)와 같다.
 */
class GreetingTopicTest {

    private static final UUID MEMORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final Instant NOW = Instant.parse("2026-11-01T15:00:00Z");
    private static final GreetingDay TODAY = GreetingDay.of(MEMORY_ID, NOW);

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "종이접기 | creative | ongoing | 사용자는 요즘 종이접기를 하고 있다. | 그 종이접기, 요즘도 해?/뭐 만들었는지 얘기 좀 해 봐.",
            "어린 왕자 | book | ongoing | 사용자는 어린 왕자를 읽고 있다. | 그 어린 왕자,/어디까지 읽었어?",
            "재즈 | music | ongoing | 사용자는 재즈를 자주 듣는다. | 요즘도 재즈 들어?/좋은 곡 있으면 나도 좀 알자.",
            "파스타 | food | cooking_plan | 사용자는 파스타를 만들어 보고 싶다. | 그 파스타, 만들어 봤어?/어떻게 됐나 좀 궁금해서.",
            "취미 | creative | hobby_exploring | 사용자는 새로운 취미를 찾고 있다. | 취미는 좀 골랐어?/후보라도 얘기해 봐."
    })
    void 지금_하고_있거나_하려는_일은_이어서_묻는다(String name, String category, String context, String summary, String expected) {
        assertThat(headline(name, category, context, summary, summary)).contains(expected.replace("/", "\n"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "사용자는 어린 왕자를 좋아한다.",
            "사용자는 어린 왕자를 읽고 싶다.",
            "사용자는 어린 왕자를 다 읽었다.",
            "사용자는 어린 왕자를 읽고 있지 않다.",
            "사용자가 어린 왕자를 읽고 있다면 즐거울 것이라고 말했다."
    })
    void 좋아하거나_이미_끝낸_일을_지금_하는_일처럼_묻지_않는다(String summary) {
        assertThat(headline("어린 왕자", "book", "ongoing", summary, summary)).isEmpty();
    }

    @Test
    void 좋아하는_소재는_하루마다_다른_말로_묻는다() {
        // given
        String summary = "사용자는 아줄을 좋아한다.";
        GreetingCandidates candidates = candidatesOf(summary);
        GreetingTopic topic = GreetingTopic.of(MEMORY_ID.toString(), "아줄", "game", "preference", summary);
        GreetingDay tomorrow = GreetingDay.of(MEMORY_ID, NOW.plus(Duration.ofDays(1)));

        // when
        Optional<String> todayLine = topic.headline(candidates, TODAY);
        Optional<String> tomorrowLine = topic.headline(candidates, tomorrow);

        // then
        assertThat(List.of(todayLine.orElseThrow(), tomorrowLine.orElseThrow())).containsExactlyInAnyOrder(
                "아줄 좋아한다며.\n뭐가 그렇게 재밌어?", "아줄 말고 꽂힌 게임 있어?\n나도 좀 알자.");
    }

    @Test
    void 기억에_없는_소재나_근거로는_인사하지_않는다() {
        // given
        String summary = "사용자는 아줄을 좋아한다.";

        // when / then
        assertThat(headline("체스", "game", "preference", summary, summary)).isEmpty();
        assertThat(headline("아줄", "game", "preference", summary, "사용자는 아줄을 하고 있다.")).isEmpty();
        assertThat(headline("아줄", "health", "preference", summary, summary)).isEmpty();
        assertThat(headline("아줄", "game", "unknown", summary, summary)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"사용자는 병원을 옮겼다.", "사용자는 게임을 그만뒀다.", "사용자는 커피를 싫어한다."})
    void 민감하거나_싫어하는_기억은_소재로_쓰지_않는다(String summary) {
        assertThat(candidatesOf(summary).isEmpty()).isTrue();
    }

    @Test
    void 기억으로_인사하는_날은_한국_날짜가_바뀔_때까지_그대로다() {
        // given: 한국 시각 11월 2일 0시
        GreetingDay lastMoment = GreetingDay.of(MEMORY_ID, NOW.plus(Duration.ofDays(1)).minusMillis(1));
        GreetingDay dayBefore = GreetingDay.of(MEMORY_ID, NOW.minusMillis(1));

        // when / then
        assertThat(lastMoment).isEqualTo(TODAY);
        assertThat(dayBefore.getNumber()).isNotEqualTo(TODAY.getNumber());
    }

    private static Optional<String> headline(String name, String category, String context, String summary, String evidence) {
        GreetingTopic topic = GreetingTopic.of(MEMORY_ID.toString(), name, category, context, evidence);
        return topic.headline(candidatesOf(summary), TODAY);
    }

    private static GreetingCandidates candidatesOf(String summary) {
        return GreetingCandidates.from(List.of(GreetingMemory.of(MEMORY_ID, summary, NOW)));
    }
}
