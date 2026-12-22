package ur.here.voice.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ur.here.voice.domain.enums.VoiceCallState;

class VoiceUsageTest {

    // 한국 시각 2026-12-16 12:00
    private final Instant now = Instant.parse("2026-12-16T03:00:00Z");
    private final UUID userId = UUID.randomUUID();
    private final VoiceUsageLimits limits = VoiceUsageLimits.ofSeconds(300, 600, 1800);

    private long remaining(List<VoiceCall> calls) {
        return VoiceUsage.of(calls, limits, now).remainingSeconds();
    }

    @Test
    void 처음_쓰면_통화_한_번_한도인_5분이다() {
        // given / when / then
        assertThat(remaining(List.of())).isEqualTo(300);
    }

    @Test
    void 오늘_8분을_썼으면_2분만_남는다() {
        // given
        List<VoiceCall> calls = List.of(VoiceCallFixture.endedCall(userId, now.minusSeconds(3600), now.minusSeconds(3600 - 480)));

        // when / then
        assertThat(remaining(calls)).isEqualTo(120);
    }

    @Test
    void 하루는_한국_날짜로_바뀐다() {
        // given: 한국 시각 어제 23:55~오늘 00:05(10분) 통화. 오늘 몫은 5분
        Instant midnight = Instant.parse("2026-12-15T15:00:00Z");
        List<VoiceCall> calls = List.of(VoiceCallFixture.endedCall(userId, midnight.minusSeconds(300), midnight.plusSeconds(300)));

        // when / then: 오늘 남은 것 = 10분 - 5분
        assertThat(remaining(calls)).isEqualTo(300);
    }

    @Test
    void 이번_달_30분을_다_쓰면_0이다() {
        // given: 이번 달 다른 날들에 30분
        Instant earlier = Instant.parse("2026-12-05T03:00:00Z");
        List<VoiceCall> calls = List.of(
                VoiceCallFixture.endedCall(userId, earlier, earlier.plusSeconds(600)),
                VoiceCallFixture.endedCall(userId, earlier.plusSeconds(86400), earlier.plusSeconds(86400 + 600)),
                VoiceCallFixture.endedCall(userId, earlier.plusSeconds(2 * 86400), earlier.plusSeconds(2 * 86400 + 600)));

        // when / then
        assertThat(remaining(calls)).isZero();
    }

    @Test
    void 시작이_확인되지_않은_통화는_사용_시간에_넣지_않는다() {
        // given
        VoiceCall unconfirmed = VoiceCallFixture.call(userId, VoiceCallState.ACTIVE, now.minusSeconds(240), now.plusSeconds(20), false);

        // when / then
        assertThat(remaining(List.of(unconfirmed))).isEqualTo(300);
    }

    @Test
    void 한도를_바꾸면_바뀐_한도로_계산한다() {
        // given: 하루 한도를 20분으로 올림, 오늘 12분 씀
        VoiceUsageLimits raised = VoiceUsageLimits.ofSeconds(300, 1200, 1800);
        List<VoiceCall> calls = List.of(VoiceCallFixture.endedCall(userId, now.minusSeconds(3600), now.minusSeconds(3600 - 720)));

        // when / then: 예전 한도(10분)면 0이지만, 바뀐 한도로는 5분
        assertThat(VoiceUsage.of(calls, limits, now).remainingSeconds()).isZero();
        assertThat(VoiceUsage.of(calls, raised, now).remainingSeconds()).isEqualTo(300);
    }

    @Test
    void 하루_한도가_통화_한도보다_작은_설정은_만들_수_없다() {
        // given / when / then
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> VoiceUsageLimits.ofSeconds(300, 200, 1800))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 사용량은_한국의_내일_0시와_다음_달_1일_0시에_0으로_돌아간다() {
        // given
        VoiceUsage usage = VoiceUsage.of(List.of(), limits, now);

        // when / then
        assertThat(usage.nextDayStart()).isEqualTo(Instant.parse("2026-12-16T15:00:00Z"));
        assertThat(usage.nextMonthStart()).isEqualTo(Instant.parse("2026-12-31T15:00:00Z"));
    }
}
