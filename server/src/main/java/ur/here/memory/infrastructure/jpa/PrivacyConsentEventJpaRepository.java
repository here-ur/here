package ur.here.memory.infrastructure.jpa;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ur.here.memory.domain.PrivacyConsentEvent;

public interface PrivacyConsentEventJpaRepository extends JpaRepository<PrivacyConsentEvent, UUID> {
}
