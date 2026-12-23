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

public interface ConversationMessageJpaRepository extends JpaRepository<ConversationMessage, ConversationMessage.Key> {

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

    // 원문은 외래 키(on delete cascade)로 함께 지워진다
    @Modifying
    @Query(value = "delete from public.conversation_batches where user_id = :userId", nativeQuery = true)
    int deleteBatches(@Param("userId") UUID userId);

    // 회원의 원문(보관 기간 안) 중 가장 최근 것부터 limit개
    @Query(value = """
            select * from public.conversation_messages
            where user_id = :userId and created_at > :keptAfter
            order by created_at desc, id desc
            limit :limit""", nativeQuery = true)
    List<ConversationMessage> findLatestMessages(@Param("userId") UUID userId, @Param("keptAfter") Instant keptAfter,
            @Param("limit") int limit);

    // 위와 같되, 회원이 지운 기억(status = 'deleted')의 묶음에 든 원문은 뺀다
    @Query(value = """
            select m.* from public.conversation_messages m
            where m.user_id = :userId and m.created_at > :keptAfter
              and not exists (
                select 1 from public.conversation_memories d
                where d.user_id = m.user_id and d.status = 'deleted'
                  and d.source_key = encode(sha256(convert_to('conversation:' || m.batch_id::text, 'UTF8')), 'hex'))
            order by m.created_at desc, m.id desc
            limit :limit""", nativeQuery = true)
    List<ConversationMessage> findLatestRememberedMessages(@Param("userId") UUID userId,
            @Param("keptAfter") Instant keptAfter, @Param("limit") int limit);

    // 이미 보여 준 마지막 원문(before, id)보다 앞선 것. 같은 시각의 원문이 빠지거나 겹치지 않게 id까지 비교한다
    @Query(value = """
            select * from public.conversation_messages
            where user_id = :userId and created_at > :keptAfter
              and (created_at, id) < (:before, :id)
            order by created_at desc, id desc
            limit :limit""", nativeQuery = true)
    List<ConversationMessage> findLatestMessagesBeforeCursor(@Param("userId") UUID userId, @Param("before") Instant before,
            @Param("id") UUID id, @Param("keptAfter") Instant keptAfter, @Param("limit") int limit);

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

    // 앱이 다시 보낸 원문 중 이미 저장된 것
    @Query("select m from ConversationMessage m where m.userId = :userId and m.id in :ids")
    List<ConversationMessage> findByIds(@Param("userId") UUID userId, @Param("ids") Collection<UUID> ids);

    // 회원의 원문 전부(보관 기간 안). 순서는 Next와 같은 ID 순
    @Query("select m from ConversationMessage m where m.userId = :userId and m.createdAt > :keptAfter order by m.id")
    List<ConversationMessage> findKeptMessages(@Param("userId") UUID userId, @Param("keptAfter") Instant keptAfter);

    // 회원의 원문(보관 기간 안) 개수와 마지막으로 받은 시각. 원문 내용은 읽지 않는다
    @Query("select count(m), max(m.receivedAt) from ConversationMessage m where m.userId = :userId and m.createdAt > :keptAfter")
    List<Object[]> findKeptMessageStats(@Param("userId") UUID userId, @Param("keptAfter") Instant keptAfter);
}
