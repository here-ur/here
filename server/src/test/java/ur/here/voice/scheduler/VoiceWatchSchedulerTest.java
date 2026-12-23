package ur.here.voice.scheduler;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ur.here.common.fake.FakeClock;
import ur.here.common.fake.FakeSerialScheduler;
import ur.here.voice.domain.VoiceCallFixture;
import ur.here.voice.fake.FakeLiveSessionObserver;
import ur.here.voice.fake.InMemoryVoiceCallRepository;
import ur.here.voice.service.VoiceWatchLauncher;
import ur.here.voice.service.VoiceWatchProperties;
import ur.here.voice.service.VoiceWatchServiceImpl;

class VoiceWatchSchedulerTest {

    private static final int MAX_WATCHERS = 2;
    private static final Duration OPEN_TIMEOUT = Duration.ofSeconds(5);

    private FakeClock clock;
    private InMemoryVoiceCallRepository repository;
    /** 감시자마다 하나씩 만든 가짜 실행기 */
    private final List<FakeSerialScheduler> createdSchedulers = new ArrayList<>();
    private VoiceWatchLauncher voiceWatchLauncher;
    private VoiceWatchScheduler voiceWatchScheduler;

    @BeforeEach
    void setUp() {
        clock = new FakeClock(Instant.parse("2026-12-16T03:00:00Z"));
        repository = new InMemoryVoiceCallRepository();
        VoiceWatchServiceImpl service = new VoiceWatchServiceImpl(repository, clock);
        FakeLiveSessionObserver openai = new FakeLiveSessionObserver();
        VoiceWatchProperties properties = new VoiceWatchProperties(true, MAX_WATCHERS, Duration.ofSeconds(8));
        voiceWatchLauncher = new VoiceWatchLauncher(service, openai, this::newScheduler, clock, properties);
        voiceWatchScheduler = new VoiceWatchScheduler(service, voiceWatchLauncher);
    }

    private FakeSerialScheduler newScheduler() {
        FakeSerialScheduler scheduler = new FakeSerialScheduler(clock);
        createdSchedulers.add(scheduler);
        return scheduler;
    }

    private void saveOpenCalls(int count) {
        Instant now = clock.instant();
        for (int i = 0; i < count; i++) {
            UUID userId = UUID.randomUUID();
            repository.saveVoiceCall(VoiceCallFixture.active(userId, now, now.plusSeconds(300)));
        }
    }

    @Test
    void 감시자가_상한에_닿으면_더_맡지_않는다() {
        // given: 열린 통화 3개, 상한 2
        saveOpenCalls(3);

        // when: 두 번 돈다
        voiceWatchScheduler.watchUnattended();
        voiceWatchScheduler.watchUnattended();

        // then: 감시자는 2개만 만들어짐
        assertThat(voiceWatchLauncher.runningWatchers()).isEqualTo(MAX_WATCHERS);
        assertThat(createdSchedulers).hasSize(MAX_WATCHERS);
    }

    @Test
    void 감시가_끝나면_자리가_비어_다시_맡는다() {
        // given: 상한까지 맡음
        saveOpenCalls(3);
        voiceWatchScheduler.watchUnattended();

        // when: 두 감시자 모두 연결이 열리지 않아 끝남
        List<FakeSerialScheduler> firstRound = List.copyOf(createdSchedulers);
        firstRound.forEach(scheduler -> scheduler.advance(OPEN_TIMEOUT));

        // then: 감시자 슬롯이 비었다
        assertThat(voiceWatchLauncher.runningWatchers()).isZero();

        // when: 다음 차례
        voiceWatchScheduler.watchUnattended();

        // then: 다시 상한까지 선점한다
        assertThat(voiceWatchLauncher.runningWatchers()).isEqualTo(MAX_WATCHERS);
        assertThat(createdSchedulers).hasSize(MAX_WATCHERS * 2);
    }
}
