package ur.here.memory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ur.here.memory.domain.enums.RunOutcome;

class MemoryOrganizeRunTest {

    /** 한국 시간 2026-12-18 03:10 */
    private static final Instant START = Instant.parse("2026-12-17T18:10:00Z");
    private static final Duration MICRO = Duration.ofNanos(1_000);

    private final UUID userId = UUID.randomUUID();

    private MemoryOrganizeRun started(Instant at) {
        return MemoryOrganizeRun.startNightly(userId, 0, List.of(), at);
    }

    @Test
    void 하루_실패_횟수는_한국_시간_자정부터_센다() {
        // given: 한국 시간 2026-12-18 03:10
        // when
        Instant dayStart = MemoryOrganizeRun.dayStart(START);

        // then: 한국 2026-12-18 00:00 = UTC 12-17 15:00
        assertThat(dayStart).isEqualTo(Instant.parse("2026-12-17T15:00:00Z"));
    }

    @Test
    void 정리를_시작한_지_2분이_되면_더는_진행_중으로_보지_않는다() {
        // given
        MemoryOrganizeRun run = started(START);
        Instant leaseEnd = START.plus(Duration.ofMinutes(2));
        Instant justBefore = leaseEnd.minus(MICRO);

        // when / then
        assertThat(run.isActive(justBefore)).isTrue();
        assertThat(run.isActive(leaseEnd)).isFalse();
    }

    @Test
    void 오늘_실패한_정리는_하루_실패_횟수에_넣는다() {
        // given
        MemoryOrganizeRun run = started(START);
        run.fail(START.plus(Duration.ofSeconds(30)));
        Instant dayStart = MemoryOrganizeRun.dayStart(START);

        // when / then
        assertThat(run.isNightlyFailureSince(dayStart, START.plus(Duration.ofMinutes(5)))).isTrue();
    }

    @Test
    void 서버가_꺼져_2분_안에_끝내지_못한_정리도_하루_실패_횟수에_넣는다() {
        // given: 서버가 꺼져 결과도 실패도 남기지 못함
        MemoryOrganizeRun run = started(START);
        Instant dayStart = MemoryOrganizeRun.dayStart(START);
        Instant leaseEnd = START.plus(Duration.ofMinutes(2));

        // when / then
        assertThat(run.isNightlyFailureSince(dayStart, leaseEnd.minus(MICRO))).isFalse();
        assertThat(run.isNightlyFailureSince(dayStart, leaseEnd)).isTrue();
    }

    @Test
    void 성공한_정리는_하루_실패_횟수에_넣지_않는다() {
        // given
        MemoryOrganizeRun run = started(START);
        run.complete(START.plus(Duration.ofSeconds(30)));
        Instant dayStart = MemoryOrganizeRun.dayStart(START);

        // when / then
        assertThat(run.isNightlyFailureSince(dayStart, START.plus(Duration.ofHours(1)))).isFalse();
    }

    @Test
    void 어제_실패한_정리는_오늘_실패_횟수에_넣지_않는다() {
        // given: 하루 전에 실패
        Instant yesterday = START.minus(Duration.ofDays(1));
        MemoryOrganizeRun run = started(yesterday);
        run.fail(yesterday.plus(Duration.ofSeconds(30)));
        Instant dayStart = MemoryOrganizeRun.dayStart(START);

        // when / then
        assertThat(run.isNightlyFailureSince(dayStart, START)).isFalse();
    }

    @Test
    void 이미_성공한_정리는_나중에_실패로_바뀌지_않는다() {
        // given
        MemoryOrganizeRun run = started(START);
        run.complete(START.plus(Duration.ofSeconds(30)));

        // when
        run.fail(START.plus(Duration.ofSeconds(40)));

        // then
        assertThat(run.getOutcome()).isEqualTo(RunOutcome.READY);
    }
}
