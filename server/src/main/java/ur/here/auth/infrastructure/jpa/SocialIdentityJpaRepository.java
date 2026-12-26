package ur.here.auth.infrastructure.jpa;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ur.here.auth.domain.SocialIdentity;

public interface SocialIdentityJpaRepository extends JpaRepository<SocialIdentity, UUID> {
}
