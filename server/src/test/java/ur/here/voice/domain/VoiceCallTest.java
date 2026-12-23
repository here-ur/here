package ur.here.voice.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ur.here.voice.domain.enums.VoiceCallState;

class VoiceCallTest {

    private final Instant now = Instant.parse("2026-12-16T03:00:00Z");
    private final UUID userId = UUID.randomUUID();

    @Test
    void 시작이_확인되면_그때부터_남은_시간만큼_마감을_다시_정한다() {
        // given: 준비 중(시작 미확인) 통화
        VoiceCall call = VoiceCallFixture.call(userId, VoiceCallState.ACTIVE, now.minusSeconds(3), now.plusSeconds(17), false);

        // when
        call.confirmStart(now, 120, true);

        // then
        assertThat(call.isMeteringStartConfirmed()).isTrue();
        assertThat(call.getStartedAt()).isEqualTo(now);
        assertThat(call.getDeadlineAt()).isEqualTo(now.plusSeconds(120));
        assertThat(call.getState()).isEqualTo(VoiceCallState.ACTIVE);
    }

    @Test
    void 남은_한도가_없으면_시작하자마자_끊는_중으로_둔다() {
        // given
        VoiceCall call = VoiceCallFixture.call(userId, VoiceCallState.ACTIVE, now.minusSeconds(3), now.plusSeconds(17), false);

        // when
        call.confirmStart(now, 0, true);

        // then
        assertThat(call.getState()).isEqualTo(VoiceCallState.CLOSING);
        assertThat(call.getDeadlineAt()).isEqualTo(now);
        assertThat(call.getCloseRequestedAt()).isEqualTo(now);
    }

    @Test
    void 탈퇴한_회원은_한도가_남아도_시작하자마자_끊는다() {
        // given
        VoiceCall call = VoiceCallFixture.call(userId, VoiceCallState.ACTIVE, now.minusSeconds(3), now.plusSeconds(17), false);

        // when
        call.confirmStart(now, 300, false);

        // then
        assertThat(call.getState()).isEqualTo(VoiceCallState.CLOSING);
    }

    @Test
    void 시작_확인은_한_번만_적용된다() {
        // given
        VoiceCall call = VoiceCallFixture.call(userId, VoiceCallState.ACTIVE, now.minusSeconds(3), now.plusSeconds(17), false);
        call.confirmStart(now, 120, true);

        // when: 같은 알림이 한 번 더 옴
        call.confirmStart(now.plusSeconds(10), 300, true);

        // then
        assertThat(call.getDeadlineAt()).isEqualTo(now.plusSeconds(120));
    }

    @Test
    void 마감이_지났거나_종료_요청이_있으면_끊어야_한다() {
        // given
        VoiceCall overdue = VoiceCallFixture.active(userId, now.minusSeconds(300), now);
        VoiceCall running = VoiceCallFixture.active(userId, now.minusSeconds(10), now.plusSeconds(290));
        VoiceCall requested = VoiceCallFixture.active(userId, now.minusSeconds(10), now.plusSeconds(290));
        requested.requestClose(now);

        // when / then
        assertThat(overdue.closeDue(now, true)).isTrue();
        assertThat(running.closeDue(now, true)).isFalse();
        assertThat(running.closeDue(now, false)).isTrue();
        assertThat(requested.closeDue(now, true)).isTrue();
    }

    @Test
    void 시작이_확인된_통화가_닫히면_사용_시간을_남기고_종료한다() {
        // given
        VoiceCall call = VoiceCallFixture.active(userId, now.minusSeconds(60), now.plusSeconds(240));

        // when
        call.closeObserved(now, new BigDecimal("59.5"));

        // then
        assertThat(call.getState()).isEqualTo(VoiceCallState.CLOSED);
        assertThat(call.getEndedAt()).isEqualTo(now);
        assertThat(call.getProviderUsageSeconds()).isEqualByComparingTo("59.5");
    }

    @Test
    void 시작도_안_한_통화가_닫히면_취소로_남기고_사용_시간에_넣지_않는다() {
        // given
        VoiceCall call = VoiceCallFixture.call(userId, VoiceCallState.ACTIVE, now.minusSeconds(3), now.plusSeconds(17), false);

        // when
        call.closeObserved(now, BigDecimal.ZERO);

        // then
        assertThat(call.getState()).isEqualTo(VoiceCallState.CANCELLED);
        assertThat(call.getEndedAt()).isNull();
    }

    @Test
    void 종료_요청_시각은_처음_것을_유지한다() {
        // given
        VoiceCall call = VoiceCallFixture.active(userId, now.minusSeconds(60), now.plusSeconds(240));
        call.requestClose(now);

        // when
        call.requestClose(now.plusSeconds(30));

        // then
        assertThat(call.getCloseRequestedAt()).isEqualTo(now);
        assertThat(call.getState()).isEqualTo(VoiceCallState.CLOSING);
    }

    @Test
    void 끊어_달라는_요청이_있으면_앱에는_끝난_통화로_보인다() {
        // given
        VoiceCall call = VoiceCallFixture.active(userId, now.minusSeconds(10), now.plusSeconds(290));
        assertThat(call.isClosedForApp()).isFalse();

        // when
        call.requestClose(now);

        // then
        assertThat(call.isClosedForApp()).isTrue();
    }

    @Test
    void 맡아_둔_자리는_시간이_지나면_새_통화를_막지_않는다() {
        // given
        VoiceCall waiting = VoiceCallFixture.reserved(userId, now.plusSeconds(1));
        VoiceCall expired = VoiceCallFixture.reserved(userId, now);

        // when / then
        assertThat(waiting.blocksNewCall(now)).isTrue();
        assertThat(expired.blocksNewCall(now)).isFalse();
    }

    @Test
    void 결과를_모르는_생성은_예약_마감_1분_뒤까지_새_통화를_막는다() {
        // given
        VoiceCall call = creatingCall();
        Instant givenUpAt = call.getReservationExpiresAt().plusSeconds(60);

        // when / then
        assertThat(call.blocksNewCall(givenUpAt.minusMillis(1))).isTrue();
        assertThat(call.blocksNewCall(givenUpAt)).isFalse();
    }

    @Test
    void 시간이_지난_생성은_풀린다() {
        // given
        VoiceCall call = creatingCall();
        Instant givenUpAt = call.getReservationExpiresAt().plusSeconds(60);

        // when
        call.releaseAbandoned(givenUpAt);

        // then
        assertThat(call.getState()).isEqualTo(VoiceCallState.CANCELLED);
    }

    @Test
    void 기다리는_중인_생성은_풀지_않는다() {
        // given
        VoiceCall call = creatingCall();

        // when
        call.releaseAbandoned(now.plusSeconds(30));

        // then
        assertThat(call.getState()).isEqualTo(VoiceCallState.CREATING);
    }

    @Test
    void 끝난_통화만_새_통화를_막지_않는다() {
        // given
        VoiceCall running = VoiceCallFixture.active(userId, now.minusSeconds(10), now.plusSeconds(290));
        VoiceCall ended = VoiceCallFixture.endedCall(userId, now.minusSeconds(60), now);

        // when / then
        assertThat(running.blocksNewCall(now)).isTrue();
        assertThat(ended.blocksNewCall(now)).isFalse();
    }

    @Test
    void 회원이_통화를_끝내면_처음_요청한_시각이_남는다() {
        // given
        VoiceCall running = VoiceCallFixture.active(userId, now.minusSeconds(10), now.plusSeconds(290));
        running.endByMember(now);

        // when
        boolean requested = running.endByMember(now.plusSeconds(5));

        // then
        assertThat(requested).isTrue();
        assertThat(running.getState()).isEqualTo(VoiceCallState.CLOSING);
        assertThat(running.getCloseRequestedAt()).isEqualTo(now);
    }

    @Test
    void 이미_끝난_통화는_끝낼_것이_없다() {
        // given
        VoiceCall ended = VoiceCallFixture.endedCall(userId, now.minusSeconds(60), now);

        // when
        boolean requested = ended.endByMember(now);

        // then
        assertThat(requested).isFalse();
        assertThat(ended.getCloseRequestedAt()).isNull();
    }

    @Test
    void 시작이_확인되고_마감이_남은_통화만_이야기_중이다() {
        // given
        VoiceCall talking = VoiceCallFixture.active(userId, now.minusSeconds(60), now.plusSeconds(240));
        VoiceCall preparing = VoiceCallFixture.call(userId, VoiceCallState.ACTIVE, now.minusSeconds(3), now.plusSeconds(17), false);
        VoiceCall expired = VoiceCallFixture.active(userId, now.minusSeconds(300), now);
        VoiceCall reserved = VoiceCallFixture.reserved(userId, now.plusSeconds(60));

        // when & then
        assertThat(talking.isTalking(now, true)).isTrue();
        assertThat(preparing.isTalking(now, true)).isFalse();
        assertThat(expired.isTalking(now, true)).isFalse();
        assertThat(reserved.isTalking(now, true)).isFalse();
    }

    @Test
    void 끊어_달라고_했거나_탈퇴한_회원의_통화는_이야기_중이_아니다() {
        // given
        VoiceCall call = VoiceCallFixture.active(userId, now.minusSeconds(60), now.plusSeconds(240));
        VoiceCall closeRequested = VoiceCallFixture.active(userId, now.minusSeconds(60), now.plusSeconds(240));
        closeRequested.endByMember(now);

        // when & then
        assertThat(call.isTalking(now, false)).isFalse();
        assertThat(closeRequested.isTalking(now, true)).isFalse();
    }

    private VoiceCall creatingCall() {
        return VoiceCall.startCreation(UUID.randomUUID(), userId, now, Duration.ofSeconds(60));
    }

    @Test
    void 만들어진_통화는_시작이_확인될_때까지_정해진_시간만_기다린다() {
        // given
        VoiceCall call = creatingCall();

        // when
        boolean prepared = call.prepare("sess_1", now, Duration.ofSeconds(20));

        // then
        assertThat(prepared).isTrue();
        assertThat(call.getState()).isEqualTo(VoiceCallState.ACTIVE);
        assertThat(call.getDeadlineAt()).isEqualTo(now.plusSeconds(20));
    }

    @Test
    void 같은_통화를_다시_준비해도_마감이_늘어나지_않는다() {
        // given
        VoiceCall call = creatingCall();
        call.prepare("sess_1", now, Duration.ofSeconds(20));

        // when
        boolean prepared = call.prepare("sess_1", now.plusSeconds(5), Duration.ofSeconds(20));

        // then
        assertThat(prepared).isTrue();
        assertThat(call.getDeadlineAt()).isEqualTo(now.plusSeconds(20));
    }

    @Test
    void 만드는_사이_끝낸_통화는_준비되자마자_끊는_중으로_둔다() {
        // given
        VoiceCall call = creatingCall();
        call.endByMember(now);

        // when
        call.prepare("sess_1", now, Duration.ofSeconds(20));

        // then
        assertThat(call.getState()).isEqualTo(VoiceCallState.CLOSING);
    }
}
