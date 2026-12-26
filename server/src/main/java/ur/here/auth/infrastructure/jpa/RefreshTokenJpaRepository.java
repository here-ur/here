package ur.here.auth.infrastructure.jpa;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ur.here.auth.domain.RefreshToken;

public interface RefreshTokenJpaRepository extends JpaRepository<RefreshToken, String> {

    int countBySessionIdAndCreatedAtAfter(UUID sessionId, Instant createdAfter);

    @Modifying
    @Query("delete from RefreshToken t where t.usedAt < :usedBefore")
    void deleteUsedBefore(@Param("usedBefore") Instant usedBefore);
}
