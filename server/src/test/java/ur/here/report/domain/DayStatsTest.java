package ur.here.report.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DayStatsTest {

    private static final List<Integer> HOURS = Collections.nCopies(DayStats.HOURS_PER_DAY, 0);

    @Test
    void 원문이_지워져_줄어든_숫자로_저장된_숫자를_덮지_않는다() {
        // given
        DayStats saved = dayStats(6, 6, Map.of("회의", 3), false);
        DayStats received = dayStats(2, 2, Map.of("산책", 1), false);

        // when
        DayStats merged = saved.mergeWith(received);

        // then
        assertThat(merged).isEqualTo(saved);
    }

    @Test
    void 대화가_늘어난_날은_새로_센_숫자로_바꾼다() {
        // given
        DayStats saved = dayStats(6, 6, Map.of("산책", 1), false);
        DayStats received = dayStats(8, 8, Map.of("회의", 2), false);

        // when
        DayStats merged = saved.mergeWith(received);

        // then
        assertThat(merged).isEqualTo(received);
    }

    @Test
    void 위기로_표시된_날은_대화가_늘어도_표시를_지키고_자주_한_말을_비운다() {
        // given
        DayStats saved = dayStats(3, 0, Map.of(), true);
        DayStats received = dayStats(4, 0, Map.of("회의", 1), false);

        // when
        DayStats merged = saved.mergeWith(received);

        // then
        assertThat(merged).isEqualTo(dayStats(4, 0, Map.of(), true));
    }

    private static DayStats dayStats(int said, int replies, Map<String, Integer> words, boolean crisis) {
        return DayStats.of(LocalDate.parse("2026-12-14"), said, replies, HOURS, words, crisis);
    }
}
