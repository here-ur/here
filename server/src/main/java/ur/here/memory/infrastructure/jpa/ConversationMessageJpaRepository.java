package ur.here.memory.infrastructure.jpa;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import ur.here.memory.domain.ConversationMessage;

public interface ConversationMessageJpaRepository extends JpaRepository<ConversationMessage, UUID> {

    // 행마다 지우지 않고 한 번에 지운다
    @Transactional
    @Modifying
    @Query(value = "delete from public.conversation_messages where created_at <= :cutoff", nativeQuery = true)
    int deleteCreatedAtOrBefore(@Param("cutoff") Instant cutoff);

    // 대화 묶음(conversation_batches)은 원문을 모으는 단위라, 원문이 다 지워지면 함께 지운다
    @Transactional
    @Modifying
    @Query(value = """
            delete from public.conversation_batches b
            where not exists (
              select 1 from public.conversation_messages m
              where m.user_id = b.user_id and m.batch_id = b.id)""", nativeQuery = true)
    int deleteEmptyBatches();
}
