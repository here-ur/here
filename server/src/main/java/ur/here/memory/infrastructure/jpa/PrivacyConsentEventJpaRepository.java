package ur.here.memory.infrastructure.jpa;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ur.here.memory.domain.PrivacyConsentEvent;
import ur.here.memory.domain.enums.ConsentEventType;

public interface PrivacyConsentEventJpaRepository extends JpaRepository<PrivacyConsentEvent, UUID> {

    // 회원의 동의 이력 중 이 종류가 있는지
    boolean existsByUserIdAndEventType(UUID userId, ConsentEventType eventType);
}
