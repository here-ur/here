package ur.here.voice.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import ur.here.voice.domain.enums.VoiceCallState;

/**
 * 한 회원의 이번 달 음성 사용량. 하루·한 달은 한국 날짜 기준이고,
 * 시작이 확인된 통화만 센다(시작 전 준비 시간은 사용 시간이 아님).
 */
public final class VoiceUsage {

    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    private final List<VoiceCall> calls;
    private final VoiceUsageLimits limits;
    private final Instant now;

    private VoiceUsage(List<VoiceCall> calls, VoiceUsageLimits limits, Instant now) {
        this.calls = calls;
        this.limits = limits;
        this.now = now;
    }

    /** @param calls 같은 회원의 통화들(monthStart 이후에 쓴 것) */
    public static VoiceUsage of(Collection<VoiceCall> calls, VoiceUsageLimits limits, Instant now) {
        Objects.requireNonNull(limits, "limits");
        Objects.requireNonNull(now, "now");
        return new VoiceUsage(List.copyOf(calls), limits, now);
    }

    /** 이번 달 시작 시각(한국). 사용량을 셀 통화를 고를 때 쓴다 */
    public static Instant monthStart(Instant now) {
        return now.atZone(KOREA)
                .with(TemporalAdjusters.firstDayOfMonth())
                .truncatedTo(ChronoUnit.DAYS)
                .toInstant();
    }

    /** 지금 시작하는 통화가 쓸 수 있는 초. 0이면 바로 끊어야 한다 */
    public long remainingSeconds() {
        Instant dayStart = now.atZone(KOREA).truncatedTo(ChronoUnit.DAYS).toInstant();
        double perCall = limits.getPerCall().toSeconds();
        double leftToday = limits.getPerDay().toSeconds() - usedSecondsSince(dayStart);
        double leftThisMonth = limits.getPerMonth().toSeconds() - usedSecondsSince(monthStart(now));

        double remaining = Math.min(perCall, Math.min(leftToday, leftThisMonth));
        return Math.max(0, (long) Math.floor(remaining));
    }

    /** from부터 지금까지 쓴 초(시작이 확인된 통화만) */
    private double usedSecondsSince(Instant from) {
        return calls.stream()
                .filter(VoiceUsage::counts)
                .mapToDouble(call -> overlapSeconds(call, from))
                .sum();
    }

    /** 사용 시간에 넣는 통화인지: 시작이 확인됐고, 진행 중이거나 정상 종료된 통화 */
    private static boolean counts(VoiceCall call) {
        return call.isMeteringStartConfirmed()
                && call.getStartedAt() != null
                && (call.isOpen() || call.getState() == VoiceCallState.CLOSED);
    }

    /** 통화가 [from, now) 구간과 겹친 초. 아직 진행 중이면 지금까지로 본다 */
    private double overlapSeconds(VoiceCall call, Instant from) {
        boolean stillOpen = call.getEndedAt() == null || call.getEndedAt().isAfter(now);
        Instant end = stillOpen ? now : call.getEndedAt();
        boolean startedBefore = call.getStartedAt().isBefore(from);
        Instant start = startedBefore ? from : call.getStartedAt();
        return Math.max(0, Duration.between(start, end).toMillis()) / 1000.0;
    }
}
