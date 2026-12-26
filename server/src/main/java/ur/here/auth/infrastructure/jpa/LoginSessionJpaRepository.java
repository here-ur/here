package ur.here.auth.infrastructure.jpa;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ur.here.auth.domain.LoginSession;

public interface LoginSessionJpaRepository extends JpaRepository<LoginSession, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select s from LoginSession s
            where s.id = (select t.sessionId from RefreshToken t where t.tokenHash = :tokenHash)""")
    Optional<LoginSession> findWithLockByTokenHash(@Param("tokenHash") String tokenHash);
}
