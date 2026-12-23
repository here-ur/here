package ur.here.voice.infrastructure.jpa;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ur.here.voice.domain.VoiceCall;
import ur.here.voice.domain.VoiceUsageLimits;

public interface VoiceCallJpaRepository extends JpaRepository<VoiceCall, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from VoiceCall c where c.id = :id")
    Optional<VoiceCall> findWithLockById(@Param("id") UUID id);

    @Query("select c from VoiceCall c where c.id = :id and c.userId = :userId")
    Optional<VoiceCall> findByIdAndUserId(@Param("id") UUID id, @Param("userId") UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from VoiceCall c where c.id = :id and c.userId = :userId")
    Optional<VoiceCall> findWithLockByIdAndUserId(@Param("id") UUID id, @Param("userId") UUID userId);

    @Query("select c from VoiceCall c where c.userId = :userId and c.state not in (CLOSED, CANCELLED)")
    List<VoiceCall> findUnfinishedCalls(@Param("userId") UUID userId);

    @Query("""
            select c from VoiceCall c
            where c.userId = :userId and c.meteringStartConfirmed = true and c.startedAt is not null
              and (c.endedAt is null or c.endedAt > :since)""")
    List<VoiceCall> findUsageSince(@Param("userId") UUID userId, @Param("since") Instant since);

    @Query(value = "select exists(select 1 from public.members where user_id = :userId and withdrawn_at is null)",
            nativeQuery = true)
    boolean existsActiveMember(@Param("userId") UUID userId);

    @Query(value = "select user_id from public.members where user_id in (:userIds) and withdrawn_at is null",
            nativeQuery = true)
    List<UUID> findActiveMemberIds(@Param("userIds") Collection<UUID> userIds);

    // 살아 있는 감시자가 없는 열린 통화. 다른 서버가 잠근 통화는 건너뛴다(같은 통화를 두 감시자가 선점하지 않게)
    @Query(value = """
            select s.* from public.voice_usage_sessions s
            where s.state in ('active', 'closing')
              and not exists (
                select 1 from public.voice_watch_jobs w
                where w.call_id = s.id and w.finished_at is null and w.heartbeat_at > :staleBefore)
            order by s.deadline_at nulls last, s.id
            limit :limit
            for update of s skip locked""", nativeQuery = true)
    List<VoiceCall> findUnwatchedCallsWithLock(@Param("staleBefore") Instant staleBefore, @Param("limit") int limit);

    @Query("select l from VoiceUsageLimits l where l.id = 1")
    Optional<VoiceUsageLimits> findUsageLimits();

    // 회원 단위 advisory lock. 31은 예전 DB 함수(reserve_voice_usage)와 같은 값이라 옮기는 동안에도 서로 기다린다
    @Query(value = "select 1 from (select pg_advisory_xact_lock(hashtextextended(cast(:userId as text), 31))) l",
            nativeQuery = true)
    int lockMember(@Param("userId") UUID userId);
}
