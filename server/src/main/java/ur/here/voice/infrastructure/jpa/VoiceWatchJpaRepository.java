package ur.here.voice.infrastructure.jpa;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ur.here.voice.domain.VoiceWatch;

public interface VoiceWatchJpaRepository extends JpaRepository<VoiceWatch, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from VoiceWatch w where w.id = :id")
    Optional<VoiceWatch> findWithLockById(@Param("id") UUID id);

    // 통화의 끝나지 않은 감시 기록. 하트비트가 끊긴 것도 포함한다
    @Query("select w from VoiceWatch w where w.callId = :callId and w.finishedAt is null")
    List<VoiceWatch> findUnfinishedWatches(@Param("callId") UUID callId);

    // 행마다 지우지 않고 한 번에 지운다
    @Modifying
    @Query(value = """
            delete from public.voice_watch_jobs w
            using public.voice_usage_sessions s
            where w.call_id = s.id
              and s.state in ('closed', 'cancelled')
              and w.expires_at < :cutoff""", nativeQuery = true)
    int deleteFinishedWatchesExpiredBefore(@Param("cutoff") Instant cutoff);
}
