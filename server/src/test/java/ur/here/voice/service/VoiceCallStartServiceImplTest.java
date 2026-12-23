package ur.here.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.fake.FakeClock;
import ur.here.common.fake.FakeSerialScheduler;
import ur.here.voice.domain.VoiceCall;
import ur.here.voice.domain.VoiceCallFixture;
import ur.here.voice.domain.dto.LiveSessionRequest;
import ur.here.voice.domain.dto.LiveSessionResult;
import ur.here.voice.domain.enums.LiveRefusalReason;
import ur.here.voice.domain.enums.VoiceCallState;
import ur.here.voice.fake.AutoOpenLiveSessionObserver;
import ur.here.voice.fake.FakeLiveSessionClient;
import ur.here.voice.fake.InMemoryVoiceCallRepository;
import ur.here.voice.service.port.LiveSessionRefusedException;

/**
 * 음성 통화 시작이 중간에 실패했을 때의 뒷정리. 가짜 실행기는 스스로 돌지 않아, 감시자가 끝내 붙지 않는 상황이 된다.
 */
class VoiceCallStartServiceImplTest {

    private static final LiveSessionRequest REQUEST = LiveSessionRequest.builder()
            .instructions("지시").openingText("인사").sdpOffer("v=0").dataChannelId(Optional.empty()).build();

    private final UUID userId = UUID.randomUUID();
    private final UUID callId = UUID.randomUUID();

    private FakeClock clock;
    private InMemoryVoiceCallRepository repository;
    private FakeLiveSessionClient openai;
    private AutoOpenLiveSessionObserver observer;
    private VoiceCallStartStore store;
    private VoiceCallStartServiceImpl voiceCallStartService;

    @BeforeEach
    void setUp() {
        clock = new FakeClock(Instant.parse("2026-12-16T03:00:00Z"));
        repository = new InMemoryVoiceCallRepository();
        openai = new FakeLiveSessionClient();
        observer = new AutoOpenLiveSessionObserver();
        voiceCallStartService = createService(true, 1);
    }

    private VoiceCallStartServiceImpl createService(boolean watchEnabled, int maxWatchers) {
        store = new VoiceCallStartStore(repository, clock);
        VoiceWatchServiceImpl watchService = new VoiceWatchServiceImpl(repository, clock);
        // 감시자가 붙기를 기다리지 않는다(가짜 실행기는 스스로 돌지 않아 감시자가 붙지 않음)
        VoiceWatchProperties properties = new VoiceWatchProperties(watchEnabled, maxWatchers, Duration.ZERO);
        VoiceWatchLauncher launcher = new VoiceWatchLauncher(
                watchService, observer, () -> new FakeSerialScheduler(clock), clock, properties);
        LiveSessionCloser closer = new LiveSessionCloser(observer);
        return new VoiceCallStartServiceImpl(
                store, watchService, launcher, openai, closer, properties);
    }

    private ErrorCode startAndFail() {
        BusinessException failure = catchThrowableOfType(BusinessException.class,
                () -> voiceCallStartService.start(userId, callId, REQUEST));
        return failure.getErrorCode();
    }

    private VoiceCallState callState() {
        return repository.call(callId).getState();
    }

    @Test
    void 통화를_끊어_줄_감시가_꺼져_있으면_통화를_만들지_않는다() {
        // given
        voiceCallStartService = createService(false, 1);

        // when
        ErrorCode errorCode = startAndFail();

        // then
        assertThat(errorCode).isEqualTo(ErrorCode.VOICE_CONTROL_UNAVAILABLE);
        assertThat(openai.createdCount()).isZero();
    }

    @Test
    void 더_감시할_수_없을_만큼_통화가_많으면_통화를_만들지_않는다() {
        // given
        voiceCallStartService = createService(true, 0);

        // when
        ErrorCode errorCode = startAndFail();

        // then
        assertThat(errorCode).isEqualTo(ErrorCode.VOICE_CONTROL_UNAVAILABLE);
        assertThat(openai.createdCount()).isZero();
    }

    @Test
    void 탈퇴한_회원은_통화를_만들지_않는다() {
        // given
        repository.withdraw(userId);

        // when
        ErrorCode errorCode = startAndFail();

        // then
        assertThat(errorCode).isEqualTo(ErrorCode.VOICE_CONTROL_UNAVAILABLE);
        assertThat(openai.createdCount()).isZero();
    }

    @Test
    void OpenAI_키가_없으면_통화를_만들지_않는다() {
        // given
        openai.removeKey();

        // when
        ErrorCode errorCode = startAndFail();

        // then
        assertThat(errorCode).isEqualTo(ErrorCode.VOICE_CONTROL_UNAVAILABLE);
        assertThat(openai.createdCount()).isZero();
    }

    @Test
    void 감시자가_붙지_않으면_만든_통화를_끊고_다시_시작할_수_있게_한다() {
        // when
        ErrorCode errorCode = startAndFail();

        // then
        assertThat(errorCode).isEqualTo(ErrorCode.VOICE_CONTROL_UNAVAILABLE);
        assertThat(observer.closedSessionIds()).containsExactly("sess_1");
        assertThat(repository.call(callId).blocksNewCall(clock.instant())).isFalse();
    }

    @Test
    void 끊겼는지_확인하지_못한_통화는_새_통화를_막는다() {
        // given
        observer.stopConfirmingClose();

        // when
        startAndFail();

        // then
        assertThat(callState()).isEqualTo(VoiceCallState.CLOSING);
        assertThat(repository.call(callId).blocksNewCall(clock.instant())).isTrue();
    }

    @Test
    void 연결하는_사이_회원이_끝내면_만든_통화를_끊는다() {
        // given
        openai.whileCreating(() -> repository.call(callId).endByMember(clock.instant()));

        // when
        ErrorCode errorCode = startAndFail();

        // then
        assertThat(errorCode).isEqualTo(ErrorCode.VOICE_CONTROL_UNAVAILABLE);
        assertThat(observer.closedSessionIds()).containsExactly("sess_1");
    }

    @Test
    void 연결_정보가_잘못된_통화는_내주지_않고_끊는다() {
        // given
        openai.answer(LiveSessionResult.of("sess_1", "", "model", "voice"));

        // when
        ErrorCode errorCode = startAndFail();

        // then
        assertThat(errorCode).isEqualTo(ErrorCode.VOICE_CONTROL_UNAVAILABLE);
        assertThat(observer.closedSessionIds()).containsExactly("sess_1");
    }

    @Test
    void 끊긴_것이_확인된_통화는_새_통화를_막지_않는다() {
        // given
        openai.answer(LiveSessionResult.of("sess_1", "", "model", "voice"));

        // when
        startAndFail();

        // then
        assertThat(callState()).isEqualTo(VoiceCallState.CANCELLED);
    }

    @Test
    void OpenAI가_거절하면_바로_다시_시작할_수_있다() {
        // given
        openai.failWith(new LiveSessionRefusedException(400, LiveRefusalReason.OTHER));

        // when
        ErrorCode errorCode = startAndFail();

        // then
        assertThat(errorCode).isEqualTo(ErrorCode.VOICE_PROVIDER_UNAVAILABLE);
        assertThat(callState()).isEqualTo(VoiceCallState.CANCELLED);
    }

    @Test
    void 통화가_만들어졌는지_모르면_새_통화를_막는다() {
        // given
        openai.failWith(new IllegalStateException("timeout"));

        // when
        ErrorCode errorCode = startAndFail();

        // then
        assertThat(errorCode).isEqualTo(ErrorCode.VOICE_CONTROL_UNAVAILABLE);
        assertThat(repository.call(callId).blocksNewCall(clock.instant())).isTrue();
    }

    @Test
    void 결과를_모르는_실패_뒤에도_잠시_후_다시_시작할_수_있다() {
        // given
        openai.failWith(new IllegalStateException("timeout"));
        startAndFail();
        clock.advance(Duration.ofMinutes(2));

        // when
        store.beginCreation(userId, UUID.randomUUID());

        // then
        assertThat(callState()).isEqualTo(VoiceCallState.CANCELLED);
    }

    @Test
    void 자리가_풀린_뒤_늦게_만들어진_통화는_끊는다() {
        // given: OpenAI가 응답하기 전에 예약이 취소되고 새 통화가 시작됐다
        openai.whileCreating(() -> {
            clock.advance(Duration.ofMinutes(2));
            store.beginCreation(userId, UUID.randomUUID());
        });

        // when
        ErrorCode errorCode = startAndFail();

        // then
        assertThat(errorCode).isEqualTo(ErrorCode.VOICE_CONTROL_UNAVAILABLE);
        assertThat(callState()).isEqualTo(VoiceCallState.CANCELLED);
        assertThat(observer.closedSessionIds()).containsExactly("sess_1");
    }

    @Test
    void 시간이_지난_예약은_풀고_새로_시작한다() {
        // given
        VoiceCall expired = VoiceCallFixture.reserved(userId, clock.instant());
        repository.saveVoiceCall(expired);

        // when
        startAndFail();

        // then
        assertThat(expired.getState()).isEqualTo(VoiceCallState.CANCELLED);
        assertThat(openai.createdCount()).isEqualTo(1);
    }
}
