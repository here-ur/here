package ur.here.voice.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.voice.domain.VoiceCall;
import ur.here.voice.domain.VoiceUsage;
import ur.here.voice.domain.VoiceUsageLimits;
import ur.here.voice.service.port.VoiceCallRepository;

/**
 * 통화를 시작하는 단계마다 DB에 남긴다. OpenAI 요청이 트랜잭션 안에 들어가지 않게 단계별로 트랜잭션을 나눈다.
 */
@Component
@RequiredArgsConstructor
class VoiceCallStartStore {

    private static final int TIMEOUT_SECONDS = 3;

    private final VoiceCallRepository voiceCallRepository;
    private final Clock clock;

    /** 예약하고 생성 중으로 저장한다. 회원 락으로 두 기기에서 동시에 시작하는 race condition을 막는다 */
    @Transactional(timeout = TIMEOUT_SECONDS)
    public void beginCreation(UUID userId, UUID callId) {
        // 회원 단위 advisory lock: 이 트랜잭션이 끝날 때까지 같은 회원의 다른 시작 요청은 대기
        voiceCallRepository.lockMember(userId);
        requireActiveMember(userId);
        Instant now = clock.instant();
        // 열린 통화가 있으면 429, 만료된 예약·생성은 여기서 취소
        requireNoOtherCall(userId, now);
        VoiceUsageLimits limits = voiceCallRepository.findUsageLimits();
        // 하루·한 달 한도가 1초라도 남아 있어야 시작
        requireTimeLeft(userId, limits, now);
        VoiceCall call = VoiceCall.startCreation(callId, userId, now, limits.getReservation());
        voiceCallRepository.saveVoiceCallNow(call);
    }

    /** OpenAI가 거절해 통화가 만들어지지 않았다. 예약을 취소한다 */
    @Transactional(timeout = TIMEOUT_SECONDS)
    public void cancelCreation(UUID callId) {
        VoiceCall call = findCallWithLock(callId);
        call.cancelCreation();
        voiceCallRepository.saveVoiceCall(call);
    }

    /** 만들어진 통화를 감시할 수 있게 남기고, 시작 확인을 기다리는 마감을 돌려준다 */
    @Transactional(timeout = TIMEOUT_SECONDS)
    public Instant prepare(UUID callId, String sessionId) {
        VoiceCall call = findCallWithLock(callId);
        VoiceUsageLimits limits = voiceCallRepository.findUsageLimits();
        if (!call.prepare(sessionId, clock.instant(), limits.getPreparation())) {
            throw new IllegalStateException("call cannot be prepared");
        }
        voiceCallRepository.saveVoiceCall(call);
        return call.getDeadlineAt();
    }

    /** 연결하는 사이 종료 요청이 있었는지 */
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public boolean isCloseRequested(UUID userId, UUID callId) {
        return voiceCallRepository.findCallByIdAndUserId(callId, userId)
                .map(call -> call.getCloseRequestedAt() != null)
                .orElse(true);
    }

    /** 시작에 실패한 통화에 종료를 요청해 둔다. 지금 끊지 못해도 감시자가 끊는다 */
    @Transactional(timeout = TIMEOUT_SECONDS)
    public void requestClose(UUID callId) {
        VoiceCall call = findCallWithLock(callId);
        call.endByMember(clock.instant());
        voiceCallRepository.saveVoiceCall(call);
    }

    /** OpenAI에서 끊긴 것을 확인했다. 사용 시간은 감시자가 확인한 시작부터만 센다 */
    @Transactional(timeout = TIMEOUT_SECONDS)
    public void finish(UUID callId) {
        VoiceCall call = findCallWithLock(callId);
        call.closeObserved(clock.instant(), null);
        voiceCallRepository.saveVoiceCall(call);
    }

    private void requireActiveMember(UUID userId) {
        if (!voiceCallRepository.existsActiveMember(userId)) {
            throw new IllegalStateException("member is not active");
        }
    }

    /** 만료된 예약·생성은 취소하고, 살아 있는 통화가 있으면 거절한다 */
    private void requireNoOtherCall(UUID userId, Instant now) {
        List<VoiceCall> unfinishedCalls = voiceCallRepository.findUnfinishedCalls(userId);
        for (VoiceCall call : unfinishedCalls) {
            if (call.blocksNewCall(now)) {
                throw new BusinessException(ErrorCode.VOICE_CALL_ACTIVE);
            }
            call.releaseAbandoned(now);
            // 회원당 열린 통화는 하나라는 DB 제약이 있어, 새 통화를 넣기 전에 먼저 반영한다
            voiceCallRepository.saveVoiceCallNow(call);
        }
    }

    private void requireTimeLeft(UUID userId, VoiceUsageLimits limits, Instant now) {
        Instant monthStart = VoiceUsage.monthStart(now);
        List<VoiceCall> callsThisMonth = voiceCallRepository.findUsageSince(userId, monthStart);
        VoiceUsage usage = VoiceUsage.of(callsThisMonth, limits, now);
        if (usage.remainingSeconds() >= 1) {
            return;
        }
        if (usage.isMonthUsedUp()) {
            throw new BusinessException(ErrorCode.VOICE_MONTHLY_LIMIT);
        }
        throw new BusinessException(ErrorCode.VOICE_DAILY_LIMIT);
    }

    private VoiceCall findCallWithLock(UUID callId) {
        return voiceCallRepository.findCallWithLockById(callId)
                .orElseThrow(() -> new IllegalStateException("call not found"));
    }
}
