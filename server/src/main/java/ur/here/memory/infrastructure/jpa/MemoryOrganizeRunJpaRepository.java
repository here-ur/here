package ur.here.memory.infrastructure.jpa;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ur.here.memory.domain.MemoryOrganizeRun;

public interface MemoryOrganizeRunJpaRepository extends JpaRepository<MemoryOrganizeRun, UUID> {

    // 회원의 정리 작업 기록을 한 번에 지운다
    @Modifying
    @Query(value = "delete from public.context_worker_runs where user_id = :userId", nativeQuery = true)
    int deleteByUserId(@Param("userId") UUID userId);

    // 보관 기간이 끝난 작업 기록
    @Modifying
    @Query(value = "delete from public.context_worker_runs where created_at < :cutoff", nativeQuery = true)
    int deleteCreatedBefore(@Param("cutoff") Instant cutoff);

    // 회원들의 최근 작업 기록(진행 중인지, 오늘 실패 횟수는 엔티티가 판단)
    @Query("select r from MemoryOrganizeRun r where r.userId in :userIds and r.createdAt >= :since")
    List<MemoryOrganizeRun> findSince(@Param("userIds") Collection<UUID> userIds, @Param("since") Instant since);

    // 저장·실패 기록 전에 잠근다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from MemoryOrganizeRun r where r.id = :id")
    Optional<MemoryOrganizeRun> findWithLockById(@Param("id") UUID id);
}
