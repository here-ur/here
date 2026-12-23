package ur.here.memory.infrastructure.jpa;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ur.here.memory.domain.PrivacyConsent;

public interface PrivacyConsentJpaRepository extends JpaRepository<PrivacyConsent, UUID> {
}
