package ur.here.voice.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.voice.controller.port.VoiceCallService;
import ur.here.voice.domain.VoiceCall;
import ur.here.voice.domain.VoiceUsage;
import ur.here.voice.domain.VoiceUsageLimits;
import ur.here.voice.domain.dto.CallStatusResult;
import ur.here.voice.domain.dto.UsagePeriodResult;
import ur.here.voice.domain.dto.VoiceQuotaResult;
import ur.here.voice.service.port.VoiceCallRepository;

/**
 * 회원이 보는 음성 통화 조회와 종료 요청. 제한 시간(3초)은 Next와 같다.
 */
@RequiredArgsConstructor
@Service
public class VoiceCallServiceImpl implements VoiceCallService {

    private static final int TIMEOUT_SECONDS = 3;

    private final VoiceCallRepository voiceCallRepository;
    private final Clock clock;

    /** 내 통화의 상태를 읽는다 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public CallStatusResult findCallStatus(UUID userId, UUID callId) {
        VoiceCall call = voiceCallRepository.findCallByIdAndUserId(callId, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.VOICE_CALL_NOT_FOUND));
        Instant now = clock.instant();
        return CallStatusResult.of(call.isMeteringStartConfirmed(), call.isClosedForApp(), call.getDeadlineAt(), now);
    }

    /** 통화에 딸린 요청(맥락, 답변)은 이야기 중인 통화에서만 받는다. 남의 통화는 끝난 통화로 답한다 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public void requireTalkingCall(UUID userId, UUID callId) {
        VoiceCall call = voiceCallRepository.findCallByIdAndUserId(callId, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.VOICE_CALL_ENDED));
        Instant now = clock.instant();
        boolean memberActive = voiceCallRepository.existsActiveMember(userId);
        if (!call.isTalking(now, memberActive)) {
            throw new BusinessException(ErrorCode.VOICE_CALL_ENDED);
        }
    }

    /** 내 통화를 끊어 달라고 남긴다. 실제로 끊는 것은 감시자(VoiceWatcher)다 */
    @Override
    @Transactional(timeout = TIMEOUT_SECONDS)
    public boolean requestClose(UUID userId, UUID callId) {
        Optional<VoiceCall> myCall = voiceCallRepository.findCallWithLockByIdAndUserId(callId, userId);
        if (myCall.isEmpty()) {
            return false;
        }
        VoiceCall call = myCall.get();
        boolean requested = call.endByMember(clock.instant());
        voiceCallRepository.saveVoiceCall(call);
        return requested;
    }

    /** 이번 달 통화들로 오늘·이번 달 사용량을 계산한다 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public VoiceQuotaResult findQuota(UUID userId) {
        Instant now = clock.instant();
        Instant monthStart = VoiceUsage.monthStart(now);
        List<VoiceCall> callsThisMonth = voiceCallRepository.findUsageSince(userId, monthStart);
        VoiceUsageLimits limits = voiceCallRepository.findUsageLimits();
        VoiceUsage usage = VoiceUsage.of(callsThisMonth, limits, now);

        UsagePeriodResult day = UsagePeriodResult.of(
                limits.getPerDay(), usage.usedSecondsToday(), usage.nextDayStart());
        UsagePeriodResult month = UsagePeriodResult.of(
                limits.getPerMonth(), usage.usedSecondsThisMonth(), usage.nextMonthStart());

        // 통화 시작과 같은 기준(blocksNewCall)으로 통화 중인지 판단
        List<VoiceCall> unfinishedCalls = voiceCallRepository.findUnfinishedCalls(userId);
        boolean activeCall = unfinishedCalls.stream().anyMatch(call -> call.blocksNewCall(now));
        return VoiceQuotaResult.of(limits.getPerCall(), activeCall, day, month, now);
    }
}
