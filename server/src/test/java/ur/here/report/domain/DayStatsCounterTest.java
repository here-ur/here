package ur.here.report.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ur.here.memory.domain.dto.HistoryMessageResult;
import ur.here.memory.domain.enums.MessageRole;

class DayStatsCounterTest {

    @Test
    void 한국_날짜와_시간대로_내가_한_말과_답을_나눠_센다() {
        // given (UTC 15시 = 한국 다음 날 0시)
        List<HistoryMessageResult> messages = List.of(
                message(MessageRole.USER, "산책 다녀왔어", "2026-12-14T14:59:00Z"),
                message(MessageRole.USER, "산책 또 갔어", "2026-12-14T15:00:00Z"),
                message(MessageRole.ASSISTANT, "좋았겠다", "2026-12-14T15:01:00Z"));

        // when
        List<DayStats> dayStatsList = DayStatsCounter.count(messages, List.of());

        // then
        assertThat(dayStatsList).extracting(DayStats::getDate)
                .containsExactly(LocalDate.parse("2026-12-14"), LocalDate.parse("2026-12-15"));
        assertThat(dayStatsList).extracting(DayStats::getSaid).containsExactly(1, 1);
        assertThat(dayStatsList).extracting(DayStats::getReplies).containsExactly(0, 1);
        assertThat(dayStatsList.get(0).getHours().get(23)).isEqualTo(1);
        assertThat(dayStatsList.get(1).getHours().get(0)).isEqualTo(1);
    }

    @Test
    void 내가_한_말이_없는_날은_세지_않는다() {
        // given
        List<HistoryMessageResult> messages = List.of(
                message(MessageRole.ASSISTANT, "안녕, 왔어?", "2026-12-14T03:00:00Z"));

        // when
        List<DayStats> dayStatsList = DayStatsCounter.count(messages, List.of());

        // then
        assertThat(dayStatsList).isEmpty();
    }

    @Test
    void 위기_표현을_말한_날은_표시하고_자주_한_말을_남기지_않는다() {
        // given
        List<HistoryMessageResult> messages = List.of(
                message(MessageRole.USER, "회의 회의", "2026-12-14T03:00:00Z"),
                message(MessageRole.USER, "요즘 죽고 싶어", "2026-12-14T03:01:00Z"));

        // when
        List<DayStats> dayStatsList = DayStatsCounter.count(messages, List.of());

        // then
        assertThat(dayStatsList).singleElement().satisfies(dayStats -> {
            assertThat(dayStats.isCrisis()).isTrue();
            assertThat(dayStats.getWords()).isEmpty();
        });
    }

    @Test
    void 답에서_109를_안내한_날도_위기로_표시한다() {
        // given
        List<HistoryMessageResult> messages = List.of(
                message(MessageRole.USER, "회의 회의 다 끝났으면 좋겠어", "2026-12-14T03:00:00Z"),
                message(MessageRole.ASSISTANT, "자살예방상담전화 109에 전화할 수 있어.", "2026-12-14T03:01:00Z"));

        // when
        List<DayStats> dayStatsList = DayStatsCounter.count(messages, List.of());

        // then
        assertThat(dayStatsList).extracting(DayStats::isCrisis).containsExactly(true);
    }

    private static HistoryMessageResult message(MessageRole role, String content, String createdAt) {
        return HistoryMessageResult.of(UUID.randomUUID(), role, content, Instant.parse(createdAt));
    }
}
