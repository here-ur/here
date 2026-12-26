package ur.here.auth.infrastructure.jpa;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ur.here.auth.domain.LoginSession;

public interface LoginSessionJpaRepository extends JpaRepository<LoginSession, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select s from LoginSession s
            where s.id = (select t.sessionId from RefreshToken t where t.tokenHash = :tokenHash)""")
    Optional<LoginSession> findWithLockByTokenHash(@Param("tokenHash") String tokenHash);

    @Modifying
    @Query("update LoginSession s set s.revokedAt = :revokedAt where s.userId = :userId and s.revokedAt is null")
    void revokeByUserId(@Param("userId") UUID userId, @Param("revokedAt") Instant revokedAt);

    // 토큰은 외래키로 함께 지워진다
    @Modifying
    @Query("delete from LoginSession s where s.revokedAt is not null or s.expiresAt <= :now")
    int deleteEndedAt(@Param("now") Instant now);
}
