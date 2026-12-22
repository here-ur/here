package ur.here.memory.infrastructure.jpa;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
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

    // 요약할 묶음의 원문(보관 기간 안), 말한 순서대로
    @Query(value = """
            select * from public.conversation_messages
            where user_id = :userId and batch_id = :batchId and created_at > :keptAfter
            order by created_at, id""", nativeQuery = true)
    List<ConversationMessage> findBatchMessages(@Param("userId") UUID userId, @Param("batchId") UUID batchId,
            @Param("keptAfter") Instant keptAfter);

    // 묶음의 첫 원문보다 앞선 다른 묶음의 원문(보관 기간 안) 중 가장 최근 것부터 limit개
    @Query(value = """
            select * from public.conversation_messages
            where user_id = :userId and batch_id <> :batchId and created_at > :keptAfter
              and created_at < (
                select min(created_at) from public.conversation_messages
                where user_id = :userId and batch_id = :batchId)
            order by created_at desc, id desc
            limit :limit""", nativeQuery = true)
    List<ConversationMessage> findLatestMessagesBefore(@Param("userId") UUID userId, @Param("batchId") UUID batchId,
            @Param("keptAfter") Instant keptAfter, @Param("limit") int limit);

    // 여러 묶음의 원문(보관 기간 안), 말한 순서대로
    @Query(value = """
            select * from public.conversation_messages
            where user_id = :userId and batch_id in (:batchIds) and created_at > :keptAfter
            order by created_at, id""", nativeQuery = true)
    List<ConversationMessage> findByBatches(@Param("userId") UUID userId, @Param("batchIds") Collection<UUID> batchIds,
            @Param("keptAfter") Instant keptAfter);
}
