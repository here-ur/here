package ur.here.voice.service.port;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import ur.here.voice.domain.VoiceCall;
import ur.here.voice.domain.VoiceUsageLimits;
import ur.here.voice.domain.VoiceWatch;

/**
 * 통화 저장소 포트. 감시 기록(VoiceWatch)과 사용 한도도 통화에 딸린 것이라 함께 다룬다.
 * 잠그는 메서드는 트랜잭션 안에서만 쓴다.
 */
public interface VoiceCallRepository {

    /** 통화를 읽기만 한다. 고칠 때는 findCallWithLockById를 쓴다 */
    Optional<VoiceCall> findCallById(UUID callId);

    /** 다른 감시자와 동시에 고치지 않도록 통화를 잠그고 읽는다 */
    Optional<VoiceCall> findCallWithLockById(UUID callId);

    /** 회원 본인의 통화만 찾는다(남의 통화는 없음) */
    Optional<VoiceCall> findCallByIdAndUserId(UUID callId, UUID userId);

    /** 회원 본인의 통화를 잠그고 읽는다(남의 통화는 없음) */
    Optional<VoiceCall> findCallWithLockByIdAndUserId(UUID callId, UUID userId);

    /** 회원의 통화 중 아직 끝나지 않은 것(예약·준비·진행 중) */
    List<VoiceCall> findUnfinishedCalls(UUID userId);

    /** 한 회원이 since 이후에 쓴(또는 쓰는 중인) 통화들. 사용 한도 계산용 */
    List<VoiceCall> findUsageSince(UUID userId, Instant since);

    boolean existsActiveMember(UUID userId);

    /** 주어진 회원 중 탈퇴하지 않은 회원 ID들. 여러 통화를 맡을 때 한 번에 확인한다(N+1 방지) */
    Set<UUID> findActiveMemberIds(Collection<UUID> userIds);

    /** 지금 적용 중인 음성 사용 한도(DB 설정) */
    VoiceUsageLimits findUsageLimits();

    VoiceCall saveVoiceCall(VoiceCall call);

    /**
     * 지켜보는 감시자가 없는(없거나 STALE_AFTER보다 오래 소식이 없는) 열린 통화를 잠그고 가져온다.
     * 다른 스케줄러가 이미 잠근 통화는 건너뛴다.
     */
    List<VoiceCall> findUnwatchedCallsWithLock(Instant now, int limit);

    /** 감시 기록을 잠그고 읽는다 */
    Optional<VoiceWatch> findWatchWithLockById(UUID watchId);

    VoiceWatch saveVoiceWatch(VoiceWatch watch);

    /** 끝난 통화(closed·cancelled)의 감시 기록 중 expiresAt이 cutoff보다 이른 것을 지우고, 지운 개수를 돌려준다 */
    int deleteFinishedWatchesExpiredBefore(Instant cutoff);

    /** 회원 단위 advisory lock. 트랜잭션이 끝나면 해제된다(동시에 두 통화를 시작하지 못하게) */
    void lockMember(UUID userId);

    /** 저장하고 바로 DB에 반영한다. 뒤이은 insert가 DB 제약에 걸리지 않게 순서를 지켜야 할 때 쓴다 */
    void saveVoiceCallNow(VoiceCall call);

    /** 통화의 끝나지 않은 감시 기록 */
    List<VoiceWatch> findUnfinishedWatches(UUID callId);
}
