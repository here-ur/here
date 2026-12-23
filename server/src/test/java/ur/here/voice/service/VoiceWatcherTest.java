package ur.here.voice.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ur.here.common.fake.FakeClock;
import ur.here.common.fake.FakeSerialScheduler;
import ur.here.voice.domain.VoiceCall;
import ur.here.voice.domain.VoiceCallFixture;
import ur.here.voice.domain.VoiceWatch;
import ur.here.voice.domain.dto.WatchTargetResult;
import ur.here.voice.domain.enums.VoiceCallState;
import ur.here.voice.domain.enums.VoiceWatchOutcome;
import ur.here.voice.fake.FakeLiveSessionObserver;
import ur.here.voice.fake.InMemoryVoiceCallRepository;

/**
 * 감시자 흐름. 가짜 OpenAI 연결·가짜 시계·메모리 저장소로 확인한다.
 * (지금 Node의 voice-watch-server.test.ts가 다루던 상황을 옮김)
 */
class VoiceWatcherTest {

    private final UUID userId = UUID.randomUUID();
    private FakeClock clock;
    private FakeSerialScheduler scheduler;
    private FakeLiveSessionObserver openai;
    private InMemoryVoiceCallRepository repositories;
    private VoiceWatchServiceImpl service;

    @BeforeEach
    void setUp() {
        clock = new FakeClock(Instant.parse("2026-12-16T03:00:00Z"));
        scheduler = new FakeSerialScheduler(clock);
        openai = new FakeLiveSessionObserver();
        repositories = new InMemoryVoiceCallRepository();
        service = new VoiceWatchServiceImpl(repositories, clock);
    }

    private final AtomicInteger endedCount = new AtomicInteger();

    private VoiceCall savedCall(VoiceCall call) {
        return repositories.saveVoiceCall(call);
    }

    /** 스케줄러처럼 맡을 통화를 잡고 감시자를 띄운다 */
    private WatchTargetResult launchFor(VoiceCall call) {
        List<WatchTargetResult> targets = service.claimUnwatched(20);
        assertThat(targets).extracting(WatchTargetResult::getCallId).containsExactly(call.getId());
        new VoiceWatcher(targets.getFirst(), service, openai, scheduler, clock, endedCount::incrementAndGet).start();
        scheduler.runPending();
        return targets.getFirst();
    }

    @Test
    void 마감이_되면_끊고_닫힌_걸_확인하면_사용_시간을_남긴다() {
        // given
        Instant now = clock.instant();
        VoiceCall call = savedCall(VoiceCallFixture.active(userId, now.minusSeconds(240), now.plusSeconds(60)));
        WatchTargetResult target = launchFor(call);
        openai.open();
        scheduler.runPending();

        // when: 마감까지 시간이 흐름
        scheduler.advance(Duration.ofSeconds(60));

        // then: 끊어 달라고 보냄
        assertThat(openai.closesSent()).isEqualTo(1);

        // when: OpenAI가 닫혔다고 알림
        openai.closed(new BigDecimal("299.5"));
        scheduler.runPending();

        // then
        assertThat(repositories.call(call.getId()).getState()).isEqualTo(VoiceCallState.CLOSED);
        assertThat(repositories.call(call.getId()).getProviderUsageSeconds()).isEqualByComparingTo("299.5");
        assertThat(repositories.watch(target.getWatchId()).getOutcome()).isEqualTo(VoiceWatchOutcome.CLOSED);
        assertThat(openai.terminated()).isTrue();
    }

    @Test
    void 마감_전에는_끊지_않고_살아_있음을_계속_기록한다() {
        // given
        Instant now = clock.instant();
        VoiceCall call = savedCall(VoiceCallFixture.active(userId, now, now.plusSeconds(300)));
        WatchTargetResult target = launchFor(call);
        openai.open();
        scheduler.runPending();

        // when
        scheduler.advance(Duration.ofSeconds(30));

        // then
        assertThat(openai.closesSent()).isZero();
        assertThat(repositories.watch(target.getWatchId()).getHeartbeatAt()).isAfter(now.plusSeconds(25));
    }

    @Test
    void 종료_요청이_있는_통화는_열리자마자_끊는다() {
        // given
        Instant now = clock.instant();
        VoiceCall call = VoiceCallFixture.active(userId, now.minusSeconds(10), now.plusSeconds(290));
        call.requestClose(now);
        savedCall(call);
        launchFor(call);

        // when
        openai.open();
        scheduler.runPending();

        // then
        assertThat(openai.closesSent()).isEqualTo(1);
    }

    @Test
    void 탈퇴한_회원의_통화는_열리자마자_끊는다() {
        // given
        Instant now = clock.instant();
        VoiceCall call = savedCall(VoiceCallFixture.active(userId, now.minusSeconds(10), now.plusSeconds(290)));
        repositories.withdraw(userId);
        launchFor(call);

        // when
        openai.open();
        scheduler.runPending();

        // then
        assertThat(openai.closesSent()).isEqualTo(1);
    }

    @Test
    void 통화가_시작되면_남은_한도만큼만_허용한다() {
        // given: 오늘 이미 8분 씀, 새 통화는 준비 중(시작 미확인)
        Instant now = clock.instant();
        savedCall(VoiceCallFixture.endedCall(userId, now.minusSeconds(3600), now.minusSeconds(3600 - 480)));
        VoiceCall call = savedCall(VoiceCallFixture.call(userId, VoiceCallState.ACTIVE, now, now.plusSeconds(20), false));
        launchFor(call);
        openai.open();
        scheduler.runPending();

        // when: OpenAI가 통화 시작을 알림
        openai.event("session.started");
        scheduler.runPending();

        // then: 남은 2분으로 마감이 바뀜
        assertThat(repositories.call(call.getId()).getDeadlineAt()).isEqualTo(now.plusSeconds(120));

        // when: 준비 마감(20초)은 지나도 끊지 않고, 2분이 되면 끊음
        scheduler.advance(Duration.ofSeconds(30));
        assertThat(openai.closesSent()).isZero();
        scheduler.advance(Duration.ofSeconds(90));

        // then
        assertThat(openai.closesSent()).isEqualTo(1);
    }

    @Test
    void 끊는_걸_확인하지_못하면_통화는_끊는_중으로_남고_다음_감시자가_다시_맡는다() {
        // given
        Instant now = clock.instant();
        VoiceCall call = savedCall(VoiceCallFixture.active(userId, now.minusSeconds(290), now.plusSeconds(10)));
        WatchTargetResult target = launchFor(call);
        openai.open();
        scheduler.runPending();

        // when: 마감 후 끊어 달라고 했지만 닫혔다는 알림이 오지 않음
        scheduler.advance(Duration.ofSeconds(10 + 8));

        // then: 다시 보내기는 4번까지
        assertThat(openai.closesSent()).isEqualTo(VoiceWatcher.CLOSE_ATTEMPTS);
        VoiceCall afterFail = repositories.call(call.getId());
        assertThat(afterFail.getState()).isEqualTo(VoiceCallState.CLOSING);
        assertThat(afterFail.getCloseRequestedAt()).isNotNull();
        assertThat(repositories.watch(target.getWatchId()).getOutcome()).isEqualTo(VoiceWatchOutcome.FAILED);

        // then: 다음 실행 때 이 통화를 다시 선점한다(요금 보호: 해제하지 않음)
        assertThat(service.claimUnwatched(20)).extracting(WatchTargetResult::getCallId).containsExactly(call.getId());
    }

    @Test
    void 연결이_끊기면_실패로_남긴다() {
        // given
        Instant now = clock.instant();
        VoiceCall call = savedCall(VoiceCallFixture.active(userId, now, now.plusSeconds(300)));
        WatchTargetResult target = launchFor(call);
        openai.open();
        scheduler.runPending();

        // when
        openai.socketError();
        scheduler.runPending();

        // then
        assertThat(repositories.watch(target.getWatchId()).getOutcome()).isEqualTo(VoiceWatchOutcome.FAILED);
        assertThat(repositories.call(call.getId()).getState()).isEqualTo(VoiceCallState.CLOSING);
    }

    @Test
    void 연결이_5초_안에_열리지_않으면_실패로_남긴다() {
        // given
        Instant now = clock.instant();
        VoiceCall call = savedCall(VoiceCallFixture.active(userId, now, now.plusSeconds(300)));
        WatchTargetResult target = launchFor(call);

        // when
        scheduler.advance(Duration.ofSeconds(5));

        // then
        assertThat(repositories.watch(target.getWatchId()).getOutcome()).isEqualTo(VoiceWatchOutcome.FAILED);
    }

    @Test
    void 다른_곳에서_통화가_닫히면_감시를_조용히_끝낸다() {
        // given
        Instant now = clock.instant();
        VoiceCall call = savedCall(VoiceCallFixture.active(userId, now, now.plusSeconds(300)));
        WatchTargetResult target = launchFor(call);
        openai.open();
        scheduler.runPending();

        // when: 사용자가 통화를 끝내 통화가 닫힘
        VoiceCallFixture.closeElsewhere(call, clock.instant());
        scheduler.advance(VoiceWatcher.HEARTBEAT_EVERY);

        // then: 끊어 달라고 보내지 않고 감시만 끝냄
        assertThat(openai.closesSent()).isZero();
        assertThat(repositories.watch(target.getWatchId()).getOutcome()).isEqualTo(VoiceWatchOutcome.CLOSED);
        assertThat(scheduler.isShutdown()).isTrue();
    }

    @Test
    void 살아_있는_감시자가_있는_통화는_다시_맡지_않는다() {
        // given
        Instant now = clock.instant();
        VoiceCall call = savedCall(VoiceCallFixture.active(userId, now, now.plusSeconds(300)));
        launchFor(call);
        openai.open();
        scheduler.runPending();

        // when
        scheduler.advance(Duration.ofSeconds(20));

        // then
        assertThat(service.claimUnwatched(20)).isEmpty();
    }

    @Test
    void 감시자가_소식이_없으면_10초_뒤_다른_감시자가_맡는다() {
        // given: 감시를 맡았지만 감시자가 사라짐(하트비트 없음)
        Instant now = clock.instant();
        VoiceCall call = savedCall(VoiceCallFixture.active(userId, now, now.plusSeconds(300)));
        repositories.saveVoiceWatch(VoiceWatch.start(call.getId(), now));

        // when / then
        assertThat(service.claimUnwatched(20)).isEmpty();
        clock.advance(VoiceWatch.STALE_AFTER.plusSeconds(1));
        assertThat(service.claimUnwatched(20)).extracting(WatchTargetResult::getCallId).containsExactly(call.getId());
    }

    @Test
    void 감시가_끝나면_타이머와_연결을_정리하고_끝났다고_한_번만_알린다() {
        // given
        Instant now = clock.instant();
        VoiceCall call = savedCall(VoiceCallFixture.active(userId, now, now.plusSeconds(300)));
        launchFor(call);
        openai.open();
        scheduler.runPending();

        // when: 통화가 닫히고, 그 뒤에 오류 알림이 한 번 더 옴
        openai.closed(new BigDecimal("12"));
        scheduler.runPending();
        openai.socketError();
        scheduler.runPending();

        // then
        assertThat(endedCount.get()).isEqualTo(1);
        assertThat(scheduler.isShutdown()).isTrue();
        assertThat(openai.terminated()).isTrue();
    }

    @Test
    void 실패로_끝나도_끝났다고_알린다() {
        // given
        Instant now = clock.instant();
        VoiceCall call = savedCall(VoiceCallFixture.active(userId, now, now.plusSeconds(300)));
        launchFor(call);

        // when: 연결이 열리지 않음
        scheduler.advance(VoiceWatcher.OPEN_TIMEOUT);

        // then
        assertThat(endedCount.get()).isEqualTo(1);
        assertThat(scheduler.isShutdown()).isTrue();
    }
}
