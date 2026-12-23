package ur.here.memory.infrastructure.jpa;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ur.here.memory.domain.ChatContextState;

public interface ChatContextStateJpaRepository extends JpaRepository<ChatContextState, UUID> {

    // 대화 요약 행이 없으면 빈 행(버전 0)을 만든다
    @Modifying
    @Query(value = "insert into public.chat_context_state (user_id) values (:userId) on conflict do nothing", nativeQuery = true)
    int createIfMissing(@Param("userId") UUID userId);

    // 대화 요약을 읽고 잠근다(저장 직전 버전 비교)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ChatContextState s where s.userId = :userId")
    Optional<ChatContextState> findWithLockByUserId(@Param("userId") UUID userId);

    @Modifying
    @Query(value = "delete from public.chat_context_state where user_id = :userId", nativeQuery = true)
    int deleteStateByUserId(@Param("userId") UUID userId);

    // 대화 요약에 반영한 묶음 기록
    @Modifying
    @Query(value = "delete from public.chat_context_sources where user_id = :userId", nativeQuery = true)
    int deleteSourcesByUserId(@Param("userId") UUID userId);
}
