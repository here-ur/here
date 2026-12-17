package ur.here.common.fake;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import ur.here.common.service.port.SerialScheduler;

/**
 * 가짜 실행기. 할 일은 줄을 세워 두었다가 runPending()/advance()에서 차례로 실행한다(실제와 같이 한 줄로).
 */
public final class FakeSerialScheduler implements SerialScheduler, SerialScheduler.Factory {

    private final FakeClock clock;
    private final Deque<Runnable> ready = new ArrayDeque<>();
    private final List<Timer> timers = new ArrayList<>();
    private boolean shutdown;

    public FakeSerialScheduler(FakeClock clock) {
        this.clock = clock;
    }

    @Override
    public SerialScheduler create() {
        return this;
    }

    public boolean isShutdown() {
        return shutdown;
    }

    @Override
    public void execute(Runnable task) {
        if (!shutdown) {
            ready.add(task);
        }
    }

    @Override
    public Cancellable schedule(Duration delay, Runnable task) {
        Instant at = clock.instant().plus(delay);
        return add(new Timer(at, null, task));
    }

    @Override
    public Cancellable repeat(Duration every, Runnable task) {
        Instant at = clock.instant().plus(every);
        return add(new Timer(at, every, task));
    }

    private Cancellable add(Timer timer) {
        if (!shutdown) {
            timers.add(timer);
        }
        return () -> timer.cancelled = true;
    }

    @Override
    public void shutdown() {
        shutdown = true;
    }

    public void runPending() {
        while (!ready.isEmpty()) {
            ready.poll().run();
        }
    }

    /** 시간을 넘기며 때가 된 타이머를 순서대로 실행한다 */
    public void advance(Duration duration) {
        Instant until = clock.instant().plus(duration);
        runPending();
        while (true) {
            Timer next = timers.stream()
                    .filter(t -> !t.cancelled && !t.at.isAfter(until))
                    .min(Comparator.comparing(t -> t.at))
                    .orElse(null);
            if (next == null || shutdown) {
                break;
            }
            timers.remove(next);
            Duration step = Duration.between(clock.instant(), next.at);
            if (!step.isNegative()) {
                clock.advance(step);
            }
            next.task.run();
            if (next.every != null && !next.cancelled) {
                next.at = clock.instant().plus(next.every);
                timers.add(next);
            }
            runPending();
        }
        Duration rest = Duration.between(clock.instant(), until);
        if (!rest.isNegative()) {
            clock.advance(rest);
        }
    }

    private static final class Timer {
        Instant at;
        /** 반복 타이머면 간격, 한 번만이면 null */
        final Duration every;
        final Runnable task;
        boolean cancelled;

        Timer(Instant at, Duration every, Runnable task) {
            this.at = at;
            this.every = every;
            this.task = task;
        }
    }
}
