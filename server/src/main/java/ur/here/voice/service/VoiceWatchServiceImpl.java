package ur.here.voice.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.voice.controller.port.VoiceWatchService;
import ur.here.voice.domain.VoiceCall;
import ur.here.voice.domain.VoiceUsage;
import ur.here.voice.domain.VoiceUsageLimits;
import ur.here.voice.domain.VoiceWatch;
import ur.here.voice.domain.dto.CallCheckResult;
import ur.here.voice.domain.dto.WatchTargetResult;
import ur.here.voice.domain.enums.VoiceWatchOutcome;
import ur.here.voice.service.port.VoiceCallRepository;

/**
 * 감시자의 각 단계를 트랜잭션 하나로 처리한다. 규칙은 도메인(VoiceCall, VoiceWatch, VoiceUsage)에 있다.
 */
@RequiredArgsConstructor
@Service
public class VoiceWatchServiceImpl implements VoiceWatchService {

    private final VoiceCallRepository voiceCallRepository;
    private final Clock clock;

    /** 감시자 없는 통화를 선점하고 감시 기록을 만든다 */
    @Override
    @Transactional
    public List<WatchTargetResult> claimUnwatched(int limit) {
        Instant now = clock.instant();
        List<VoiceCall> unwatchedCalls = voiceCallRepository.findUnwatchedCallsWithLock(now, limit);

        Set<UUID> userIds = unwatchedCalls.stream()
                .map(VoiceCall::getUserId)
                .collect(Collectors.toSet());

        // 탈퇴 여부를 한 번에 조회(N+1 방지)
        Set<UUID> activeMemberIds = voiceCallRepository.findActiveMemberIds(userIds);

        List<WatchTargetResult> targets = new ArrayList<>();
        for (VoiceCall call : unwatchedCalls) {
            boolean memberActive = activeMemberIds.contains(call.getUserId());
            WatchTargetResult target = startWatch(call, now, memberActive);
            targets.add(target);
        }
        return targets;
    }

    /** 방금 만든 통화 하나를 이 서버가 선점한다 */
    @Override
    @Transactional
    public Optional<WatchTargetResult> claim(UUID callId) {
        Instant now = clock.instant();
        VoiceCall call = findOpenCallWithLock(callId).orElse(null);
        if (call == null) {
            return Optional.empty();
        }
        List<VoiceWatch> watches = voiceCallRepository.findUnfinishedWatches(callId);
        // 하트비트가 살아 있는 감시자가 이미 있으면 선점하지 않는다
        boolean watched = watches.stream().anyMatch(watch -> watch.isAlive(now));
        if (watched) {
            return Optional.empty();
        }
        boolean memberActive = voiceCallRepository.existsActiveMember(call.getUserId());
        WatchTargetResult target = startWatch(call, now, memberActive);
        return Optional.of(target);
    }

    /** 감시자가 OpenAI 통화에 붙어 지키고 있는지 */
    @Override
    @Transactional(readOnly = true)
    public boolean isAttached(UUID callId) {
        Instant now = clock.instant();
        List<VoiceWatch> watches = voiceCallRepository.findUnfinishedWatches(callId);
        return watches.stream().anyMatch(watch -> watch.isAttached(now));
    }

    private WatchTargetResult startWatch(VoiceCall call, Instant now, boolean memberActive) {
        VoiceWatch newWatch = VoiceWatch.start(call.getId(), now);
        VoiceWatch watch = voiceCallRepository.saveVoiceWatch(newWatch);
        boolean closeDue = call.closeDue(now, memberActive);
        boolean awaitingStart = !call.isMeteringStartConfirmed();
        return WatchTargetResult.of(watch.getId(), call.getId(), call.getProviderSessionId(),
                awaitingStart, call.getDeadlineAt(), closeDue);
    }

    /** 살아 있음을 남기고, 통화를 계속 지킬지·끊을지 알려 준다 */
    @Override
    @Transactional
    public CallCheckResult heartbeat(UUID watchId, UUID callId) {
        Instant now = clock.instant();

        VoiceWatch watch = findUnfinishedWatchWithLock(watchId).orElse(null);
        if (watch == null) {
            return CallCheckResult.stopped();
        }
        // 통화는 읽기만 하므로 잠그지 않는다. 그사이 끝나도 다음 하트비트에서 알 수 있다
        VoiceCall call = voiceCallRepository.findCallById(callId)
                .filter(VoiceCall::isOpen)
                .orElse(null);
        if (call == null) {
            // 통화가 이미 닫혔으면 감시도 끝낸다
            watch.finish(VoiceWatchOutcome.CLOSED, now);
            voiceCallRepository.saveVoiceWatch(watch);
            return CallCheckResult.callClosed();
        }
        // 하트비트를 남겨 다른 서버가 이 통화를 선점하지 않게 한다
        watch.heartbeat(now);
        voiceCallRepository.saveVoiceWatch(watch);
        boolean memberActive = voiceCallRepository.existsActiveMember(call.getUserId());
        boolean closeDue = call.closeDue(now, memberActive);
        return CallCheckResult.open(closeDue, call.getDeadlineAt());
    }

    /** 통화가 시작됐다: 남은 시간으로 마감을 다시 정한다 */
    @Override
    @Transactional
    public CallCheckResult confirmStarted(UUID watchId, UUID callId) {
        Instant now = clock.instant();
        VoiceWatch watch = findUnfinishedWatchWithLock(watchId).orElse(null);
        if (watch == null) {
            return CallCheckResult.stopped();
        }
        VoiceCall call = findOpenCallWithLock(callId).orElse(null);
        if (call == null) {
            return CallCheckResult.callClosed();
        }
        boolean memberActive = voiceCallRepository.existsActiveMember(call.getUserId());
        Instant monthStart = VoiceUsage.monthStart(now);
        List<VoiceCall> callsThisMonth = voiceCallRepository.findUsageSince(call.getUserId(), monthStart);
        VoiceUsageLimits limits = voiceCallRepository.findUsageLimits();
        VoiceUsage usage = VoiceUsage.of(callsThisMonth, limits, now);
        // 시작이 확인된 지금부터 남은 시간으로 진짜 마감을 다시 정한다(준비 시간은 사용 시간에 넣지 않음)
        long remainingSeconds = usage.remainingSeconds();

        call.confirmStart(now, remainingSeconds, memberActive);
        voiceCallRepository.saveVoiceCall(call);
        boolean closeDue = call.closeDue(now, memberActive);
        return CallCheckResult.open(closeDue, call.getDeadlineAt());
    }

    /** 통화가 닫혔다: 사용 시간을 남기고 감시를 끝낸다(두 번 와도 안전) */
    @Override
    @Transactional
    public boolean confirmClosed(UUID watchId, UUID callId, BigDecimal usageSeconds) {
        Instant now = clock.instant();
        VoiceWatch watch = voiceCallRepository.findWatchWithLockById(watchId).orElse(null);
        if (watch == null) {
            return false;
        }
        // 같은 닫힘 알림이 두 번 와도 성공으로 본다(멱등)
        if (watch.getOutcome() == VoiceWatchOutcome.CLOSED) {
            return true;
        }
        if (watch.isFinished()) {
            return false;
        }
        VoiceCall call = voiceCallRepository.findCallWithLockById(callId).orElse(null);
        if (call == null) {
            return false;
        }
        // 통화 종료와 감시 종료를 같은 트랜잭션에서 남긴다
        call.closeObserved(now, usageSeconds);
        voiceCallRepository.saveVoiceCall(call);
        watch.finish(VoiceWatchOutcome.CLOSED, now);
        voiceCallRepository.saveVoiceWatch(watch);
        return true;
    }

    /** 닫힌 걸 확인하지 못했다: 통화는 끊는 중으로 남기고 감시는 실패로 끝낸다 */
    @Override
    @Transactional
    public void fail(UUID watchId, UUID callId) {
        Instant now = clock.instant();
        VoiceWatch watch = findUnfinishedWatchWithLock(watchId).orElse(null);
        if (watch == null) {
            return;
        }
        voiceCallRepository.findCallWithLockById(callId).ifPresent(call -> {
            call.requestClose(now);
            voiceCallRepository.saveVoiceCall(call);
        });
        watch.finish(VoiceWatchOutcome.FAILED, now);
        voiceCallRepository.saveVoiceWatch(watch);
    }

    /** 끝난 통화의 오래된 감시 기록을 지운다 */
    @Override
    @Transactional
    public int deleteOldWatches() {
        Instant now = clock.instant();
        Instant cutoff = now.minus(VoiceWatch.DELETE_AFTER_EXPIRY);
        return voiceCallRepository.deleteFinishedWatchesExpiredBefore(cutoff);
    }

    /** 감시 기록을 잠그고 읽되, 이미 끝난 감시는 없는 것으로 본다 */
    private Optional<VoiceWatch> findUnfinishedWatchWithLock(UUID watchId) {
        return voiceCallRepository.findWatchWithLockById(watchId)
                .filter(watch -> !watch.isFinished());
    }

    /** 통화를 잠그고 읽되, 닫힌 통화는 없는 것으로 본다 */
    private Optional<VoiceCall> findOpenCallWithLock(UUID callId) {
        return voiceCallRepository.findCallWithLockById(callId)
                .filter(VoiceCall::isOpen);
    }
}
