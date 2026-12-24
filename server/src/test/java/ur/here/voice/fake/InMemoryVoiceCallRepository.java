package ur.here.voice.fake;

import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import ur.here.voice.domain.VoiceCall;
import ur.here.voice.domain.VoiceUsageLimits;
import ur.here.voice.domain.VoiceWatch;
import ur.here.voice.domain.enums.VoiceCallState;
import ur.here.voice.service.port.VoiceCallRepository;

/**
 * 통화 저장소(감시 기록·한도 포함)의 인메모리 Fake.
 */
public final class InMemoryVoiceCallRepository implements VoiceCallRepository {

    private final Map<UUID, VoiceCall> calls = new ConcurrentHashMap<>();
    private final Map<UUID, VoiceWatch> watches = new ConcurrentHashMap<>();
    private final Set<UUID> withdrawn = new HashSet<>();
    private VoiceUsageLimits limits = VoiceUsageLimits.ofSeconds(300, 600, 1800);

    public void changeLimits(VoiceUsageLimits limits) {
        this.limits = limits;
    }

    public void withdraw(UUID userId) {
        withdrawn.add(userId);
    }

    public VoiceCall call(UUID id) {
        return calls.get(id);
    }

    public VoiceWatch watch(UUID id) {
        return watches.get(id);
    }

    @Override
    public Optional<VoiceCall> findCallById(UUID callId) {
        return Optional.ofNullable(calls.get(callId));
    }

    @Override
    public Optional<VoiceCall> findCallWithLockById(UUID callId) {
        return Optional.ofNullable(calls.get(callId));
    }

    @Override
    public Optional<VoiceCall> findCallByIdAndUserId(UUID callId, UUID userId) {
        return Optional.ofNullable(calls.get(callId))
                .filter(c -> c.getUserId().equals(userId));
    }

    @Override
    public Optional<VoiceCall> findCallWithLockByIdAndUserId(UUID callId, UUID userId) {
        return findCallByIdAndUserId(callId, userId);
    }

    @Override
    public List<VoiceCall> findUnfinishedCalls(UUID userId) {
        return calls.values().stream()
                .filter(c -> c.getUserId().equals(userId) && !isCallFinished(c.getId()))
                .toList();
    }

    @Override
    public List<VoiceCall> findUsageSince(UUID userId, Instant since) {
        return calls.values().stream()
                .filter(c -> c.getUserId().equals(userId) && c.isMeteringStartConfirmed() && c.getStartedAt() != null)
                .filter(c -> c.getEndedAt() == null || c.getEndedAt().isAfter(since))
                .toList();
    }

    @Override
    public boolean existsActiveMember(UUID userId) {
        return !withdrawn.contains(userId);
    }

    @Override
    public Set<UUID> findActiveMemberIds(Collection<UUID> userIds) {
        return userIds.stream()
                .filter(this::existsActiveMember)
                .collect(Collectors.toSet());
    }

    @Override
    public VoiceUsageLimits findUsageLimits() {
        return limits;
    }

    @Override
    public VoiceCall saveVoiceCall(VoiceCall call) {
        calls.put(call.getId(), call);
        return call;
    }

    @Override
    public List<VoiceCall> findUnwatchedCallsWithLock(Instant now, int limit) {
        Instant staleBefore = now.minus(VoiceWatch.STALE_AFTER);
        return calls.values().stream()
                .filter(VoiceCall::isOpen)
                .filter(c -> watches.values().stream().noneMatch(w -> w.getCallId().equals(c.getId())
                        && !w.isFinished() && w.getHeartbeatAt().isAfter(staleBefore)))
                .limit(limit)
                .toList();
    }

    @Override
    public Optional<VoiceWatch> findWatchWithLockById(UUID watchId) {
        return Optional.ofNullable(watches.get(watchId));
    }

    @Override
    public int deleteFinishedWatchesExpiredBefore(Instant cutoff) {
        List<UUID> oldWatchIds = watches.values().stream()
                .filter(w -> w.getExpiresAt().isBefore(cutoff))
                .filter(w -> isCallFinished(w.getCallId()))
                .map(VoiceWatch::getId)
                .toList();
        oldWatchIds.forEach(watches::remove);
        return oldWatchIds.size();
    }

    private boolean isCallFinished(UUID callId) {
        VoiceCall call = calls.get(callId);
        if (call == null) {
            return false;
        }
        VoiceCallState state = call.getState();
        return state == VoiceCallState.CLOSED || state == VoiceCallState.CANCELLED;
    }

    @Override
    public VoiceWatch saveVoiceWatch(VoiceWatch watch) {
        watches.put(watch.getId(), watch);
        return watch;
    }

    /** 테스트는 한 스레드라 잠글 것이 없다 */
    @Override
    public void lockMember(UUID userId) {
    }

    @Override
    public void saveVoiceCallNow(VoiceCall call) {
        saveVoiceCall(call);
    }

    @Override
    public List<VoiceWatch> findUnfinishedWatches(UUID callId) {
        return watches.values().stream()
                .filter(w -> w.getCallId().equals(callId) && !w.isFinished())
                .toList();
    }
}
