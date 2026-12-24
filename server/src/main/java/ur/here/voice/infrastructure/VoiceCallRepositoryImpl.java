package ur.here.voice.infrastructure;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.voice.domain.VoiceCall;
import ur.here.voice.domain.VoiceUsageLimits;
import ur.here.voice.domain.VoiceWatch;
import ur.here.voice.infrastructure.jpa.VoiceCallJpaRepository;
import ur.here.voice.infrastructure.jpa.VoiceWatchJpaRepository;
import ur.here.voice.service.port.VoiceCallRepository;

/**
 * 통화 저장소 구현. 잠그는 메서드는 서비스의 트랜잭션 안에서만 쓴다.
 */
@RequiredArgsConstructor
@Component
class VoiceCallRepositoryImpl implements VoiceCallRepository {

    private final VoiceCallJpaRepository voiceCallJpaRepository;
    private final VoiceWatchJpaRepository voiceWatchJpaRepository;

    @Override
    public Optional<VoiceCall> findCallById(UUID callId) {
        return voiceCallJpaRepository.findById(callId);
    }

    /** 통화를 잠그고 읽는다 */
    @Override
    public Optional<VoiceCall> findCallWithLockById(UUID callId) {
        return voiceCallJpaRepository.findWithLockById(callId);
    }

    /** 회원 본인의 통화 하나 */
    @Override
    public Optional<VoiceCall> findCallByIdAndUserId(UUID callId, UUID userId) {
        return voiceCallJpaRepository.findByIdAndUserId(callId, userId);
    }

    /** 내 통화를 잠그고 읽기 */
    @Override
    public Optional<VoiceCall> findCallWithLockByIdAndUserId(UUID callId, UUID userId) {
        return voiceCallJpaRepository.findWithLockByIdAndUserId(callId, userId);
    }

    /** 회원의 끝나지 않은 통화들 */
    @Override
    public List<VoiceCall> findUnfinishedCalls(UUID userId) {
        return voiceCallJpaRepository.findUnfinishedCalls(userId);
    }

    /** 회원의 since 이후 통화들(사용량 계산용) */
    @Override
    public List<VoiceCall> findUsageSince(UUID userId, Instant since) {
        return voiceCallJpaRepository.findUsageSince(userId, since);
    }

    /** 탈퇴하지 않은 회원인지 */
    @Override
    public boolean existsActiveMember(UUID userId) {
        return voiceCallJpaRepository.existsActiveMember(userId);
    }

    /** 주어진 회원 중 탈퇴하지 않은 회원 ID들(한 번에 조회) */
    @Override
    public Set<UUID> findActiveMemberIds(Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return Set.of();
        }
        List<UUID> activeIds = voiceCallJpaRepository.findActiveMemberIds(userIds);
        return Set.copyOf(activeIds);
    }

    /** 지금 적용 중인 음성 한도 */
    @Override
    public VoiceUsageLimits findUsageLimits() {
        return voiceCallJpaRepository.findUsageLimits()
                .orElseThrow(() -> new IllegalStateException("voice_usage_limits row is missing"));
    }

    /** 통화를 저장한다 */
    @Override
    public VoiceCall saveVoiceCall(VoiceCall call) {
        return voiceCallJpaRepository.save(call);
    }

    /** 감시자 없는 열린 통화를 잠그고 가져온다(다른 서버가 잠근 통화는 건너뜀) */
    @Override
    public List<VoiceCall> findUnwatchedCallsWithLock(Instant now, int limit) {
        Instant staleBefore = now.minus(VoiceWatch.STALE_AFTER);
        return voiceCallJpaRepository.findUnwatchedCallsWithLock(staleBefore, limit);
    }

    /** 감시 기록을 잠그고 읽는다 */
    @Override
    public Optional<VoiceWatch> findWatchWithLockById(UUID watchId) {
        return voiceWatchJpaRepository.findWithLockById(watchId);
    }

    /** 끝난 통화의 오래된 감시 기록을 한 번에 지운다 */
    @Override
    public int deleteFinishedWatchesExpiredBefore(Instant cutoff) {
        return voiceWatchJpaRepository.deleteFinishedWatchesExpiredBefore(cutoff);
    }

    /** 감시 기록을 저장한다 */
    @Override
    public VoiceWatch saveVoiceWatch(VoiceWatch watch) {
        return voiceWatchJpaRepository.save(watch);
    }

    /** 회원 단위 advisory lock */
    @Override
    public void lockMember(UUID userId) {
        voiceCallJpaRepository.lockMember(userId);
    }

    /** 저장하고 바로 DB에 반영한다 */
    @Override
    public void saveVoiceCallNow(VoiceCall call) {
        voiceCallJpaRepository.saveAndFlush(call);
    }

    /** 통화의 끝나지 않은 감시 기록 */
    @Override
    public List<VoiceWatch> findUnfinishedWatches(UUID callId) {
        return voiceWatchJpaRepository.findUnfinishedWatches(callId);
    }
}
