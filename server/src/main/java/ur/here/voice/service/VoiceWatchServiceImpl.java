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

    /** 감시자 없는 통화를 찾아 이 서버가 맡는다고 감시 기록을 만든다 */
    @Override
    @Transactional
    public List<WatchTargetResult> claimUnwatched(int limit) {
        Instant now = clock.instant();
        List<VoiceCall> unwatchedCalls = voiceCallRepository.findUnwatchedCallsWithLock(now, limit);

        Set<UUID> userIds = unwatchedCalls.stream()
                .map(VoiceCall::getUserId)
                .collect(Collectors.toSet());

        Set<UUID> activeMemberIds = voiceCallRepository.findActiveMemberIds(userIds);

        List<WatchTargetResult> targets = new ArrayList<>();
        for (VoiceCall call : unwatchedCalls) {
            VoiceWatch newWatch = VoiceWatch.start(call.getId(), now);
            VoiceWatch watch = voiceCallRepository.saveVoiceWatch(newWatch);
            boolean memberActive = activeMemberIds.contains(call.getUserId());
            boolean closeDue = call.closeDue(now, memberActive);
            boolean awaitingStart = !call.isMeteringStartConfirmed();
            targets.add(WatchTargetResult.of(watch.getId(), call.getId(), call.getProviderSessionId(),
                    awaitingStart, call.getDeadlineAt(), closeDue));
        }
        return targets;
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
        VoiceCall call = findOpenCallWithLock(callId).orElse(null);
        if (call == null) {
            watch.finish(VoiceWatchOutcome.CLOSED, now);
            voiceCallRepository.saveVoiceWatch(watch);
            return CallCheckResult.callClosed();
        }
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
