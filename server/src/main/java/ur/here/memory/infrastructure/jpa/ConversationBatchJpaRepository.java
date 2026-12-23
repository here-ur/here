package ur.here.memory.infrastructure.jpa;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ur.here.memory.domain.ConversationBatch;

public interface ConversationBatchJpaRepository extends JpaRepository<ConversationBatch, ConversationBatch.Key> {

    Optional<ConversationBatch> findByUserIdAndId(UUID userId, UUID id);
}
