package ur.here.auth.infrastructure.jpa;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ur.here.auth.domain.RefreshToken;

public interface RefreshTokenJpaRepository extends JpaRepository<RefreshToken, String> {

    int countBySessionIdAndCreatedAtAfter(UUID sessionId, Instant createdAfter);
}
