package ur.here.memory.infrastructure.jpa;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ur.here.memory.domain.ConversationMemory;
import ur.here.memory.domain.enums.MemoryStatus;

public interface ConversationMemoryJpaRepository extends JpaRepository<ConversationMemory, UUID> {

    // 묶음의 기억 키(sha256("conversation:" + 묶음 ID))로 기억 행을 붙인다. 기억 행이 없으면 첫 시도
    // 요약 후보: 탈퇴 안 함 + 동의 있음 + 30일 안 대화 있음 + (처음이거나, 시도가 남은 처리 중·실패 묶음). 오래 기다린 순서
    // 동의: 대화 기억을 포함한 버전(covers_conversation이면 covers_memory도 참, DB 제약)에 두 항목 동의, 철회 안 함
    // 기억 행의 상태도 함께 돌려주고, 지금 차례인지(1분·5분·30분·2시간, 처리 제한 2분)는 Java(ConversationMemory)가 거른다
    // 개수 제한을 두지 않는다: 기다리는 실패 묶음이 많아도 그 뒤의 차례인 묶음을 놓치지 않게(이관 전과 같은 결과)
    @Query(value = """
            select cb.user_id, cb.id, m.status, m.attempts, m.updated_at
            from public.conversation_batches cb
            join public.members u on u.user_id = cb.user_id and u.withdrawn_at is null
            join public.privacy_consents c on c.user_id = cb.user_id
              and c.privacy_accepted and c.sensitive_accepted and c.revoked_at is null
            join public.consent_versions v on v.version = c.version and v.covers_conversation
            left join public.conversation_memories m on m.user_id = cb.user_id
              and m.source_key = encode(sha256(convert_to('conversation:' || cb.id::text, 'UTF8')), 'hex')
            where (m.id is null or (m.status in ('pending', 'failed') and m.attempts < :maxAttempts))
              and exists (
                select 1 from public.conversation_messages t
                where t.user_id = cb.user_id and t.batch_id = cb.id and t.created_at > :keptAfter)
            order by coalesce(m.updated_at, cb.created_at), cb.user_id, cb.id""", nativeQuery = true)
    List<Object[]> findCandidateBatches(@Param("maxAttempts") int maxAttempts, @Param("keptAfter") Instant keptAfter);

    // 서버가 요약 도중 꺼지는 등으로 처리 중에 멈춘 마지막 시도를 실패로 끝낸다(더 시도하지 않음)
    @Modifying
    @Query(value = """
            update public.conversation_memories set status = 'failed'
            where status = 'pending' and attempts >= :maxAttempts and updated_at <= :leaseEnded""", nativeQuery = true)
    int failStuck(@Param("maxAttempts") int maxAttempts, @Param("leaseEnded") Instant leaseEnded);

    // 회원 단위 advisory lock(트랜잭션 종료 시 해제). Next의 기억 API와 같은 키를 써서 동시에 실행되지 않는다
    @Query(value = "select 1 from (select pg_advisory_xact_lock(hashtextextended(cast(:userId as text), 0))) l", nativeQuery = true)
    int lockMember(@Param("userId") UUID userId);

    // 탈퇴하지 않았고 대화 기억을 포함한 버전에 두 항목 동의, 철회 안 함
    @Query(value = """
            select exists (
              select 1 from public.members u
              join public.privacy_consents c on c.user_id = u.user_id
                and c.privacy_accepted and c.sensitive_accepted and c.revoked_at is null
              join public.consent_versions v on v.version = c.version and v.covers_conversation
              where u.user_id = :userId and u.withdrawn_at is null)""", nativeQuery = true)
    boolean existsConversationConsent(@Param("userId") UUID userId);

    // 탈퇴하지 않았고 기억을 포함한 버전에 두 항목 동의, 철회 안 함
    @Query(value = """
            select exists (
              select 1 from public.members u
              join public.privacy_consents c on c.user_id = u.user_id
                and c.privacy_accepted and c.sensitive_accepted and c.revoked_at is null
              join public.consent_versions v on v.version = c.version and v.covers_memory
              where u.user_id = :userId and u.withdrawn_at is null)""", nativeQuery = true)
    boolean existsMemoryConsent(@Param("userId") UUID userId);

    // 지금 받아야 하는 동의 버전(DB 제약으로 하나뿐)
    @Query(value = "select version from public.consent_versions where is_current", nativeQuery = true)
    Optional<String> findCurrentConsentVersion();

    // 지우지 않은 기억을 최근에 만든 것부터
    @Query(value = """
            select * from public.conversation_memories
            where user_id = :userId and status <> 'deleted'
            order by created_at desc
            limit :limit""", nativeQuery = true)
    List<ConversationMemory> findLatestMemories(@Param("userId") UUID userId, @Param("limit") int limit);

    // 뜻이 비슷한 완료된 기억을 가까운 것부터(비슷한 정도 = 1 - 코사인 거리)
    @Query(value = """
            select m.* from public.conversation_memories m
            where m.user_id = :userId and m.status = 'ready' and m.embedding_model = :embeddingModel
              and 1 - (m.embedding operator(extensions.<=>) cast(:embedding as extensions.vector)) > :minSimilarity
            order by m.embedding operator(extensions.<=>) cast(:embedding as extensions.vector), m.created_at desc
            limit :limit""", nativeQuery = true)
    List<ConversationMemory> findSimilar(@Param("userId") UUID userId, @Param("embedding") String embedding,
            @Param("embeddingModel") String embeddingModel, @Param("minSimilarity") double minSimilarity, @Param("limit") int limit);

    List<ConversationMemory> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, MemoryStatus status, Limit limit);

    // 요약을 시작하기 전에 행을 잠가 같은 묶음을 두 곳에서 시작하지 않게 한다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from ConversationMemory m where m.userId = :userId and m.sourceKey = :sourceKey")
    Optional<ConversationMemory> findWithLockBySourceKey(@Param("userId") UUID userId, @Param("sourceKey") String sourceKey);

    // 저장·실패 기록 전에 행을 잠근다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from ConversationMemory m where m.id = :id")
    Optional<ConversationMemory> findWithLockById(@Param("id") UUID id);

    // 임베딩(pgvector)은 엔티티에 없어 요약과 함께 한 문장으로 쓴다. DB 제약상 ready는 요약·임베딩이 같이 있어야 한다
    @Modifying
    @Query(value = """
            update public.conversation_memories
            set status = 'ready', summary = :summary, summary_key_version = :summaryKeyVersion,
                embedding = cast(:embedding as extensions.vector), summary_model = :summaryModel,
                prompt_version = :promptVersion, updated_at = :now
            where id = :id and status = 'pending'""", nativeQuery = true)
    int complete(@Param("id") UUID id, @Param("summary") String summary, @Param("summaryKeyVersion") int summaryKeyVersion,
            @Param("embedding") String embedding, @Param("summaryModel") String summaryModel,
            @Param("promptVersion") String promptVersion, @Param("now") Instant now);

    // 새벽 정리 대상 회원: 탈퇴 안 함 + 동의 있음 + (오늘 새벽 정리에서 안 본 기억이 있거나, 대화 요약에 반영 안 된 30일 안 대화가 있음)
    // 진행 중인 정리가 있는지, 오늘 실패 횟수는 Java(MemoryOrganizeRun)가 판단한다
    @Query(value = """
            select c.user_id
            from public.privacy_consents c
            join public.members u on u.user_id = c.user_id and u.withdrawn_at is null
            join public.consent_versions v on v.version = c.version and v.covers_conversation
            where c.privacy_accepted and c.sensitive_accepted and c.revoked_at is null
              and (exists (
                    select 1 from public.conversation_memories m
                    where m.user_id = c.user_id and m.status = 'ready'
                      and (m.nightly_reviewed_at is null or m.nightly_reviewed_at < :dayStart))
                or exists (
                    select 1 from public.conversation_batches b
                    where b.user_id = c.user_id
                      and not exists (select 1 from public.chat_context_sources s where s.user_id = b.user_id and s.batch_id = b.id)
                      and exists (
                        select 1 from public.conversation_messages t
                        where t.user_id = b.user_id and t.batch_id = b.id and t.created_at > :keptAfter)
                      and not exists (
                        select 1 from public.conversation_memories d
                        where d.user_id = b.user_id and d.status = 'deleted'
                          and d.source_key = encode(sha256(convert_to('conversation:' || b.id::text, 'UTF8')), 'hex'))))
            order by c.user_id""", nativeQuery = true)
    List<UUID> findMembersWithWork(@Param("dayStart") Instant dayStart, @Param("keptAfter") Instant keptAfter);

    // 오늘 새벽 정리에서 안 본 기억(오래 안 본 순서로 seedLimit개) + 각 기억과 검색용 숫자가 가장 가까운 완료 기억 neighborLimit개
    // 거리는 pgvector의 코사인 거리(<=>). 결과는 만든 순서로
    @Query(value = """
            with seeds as (
              select * from public.conversation_memories
              where user_id = :userId and status = 'ready'
                and (nightly_reviewed_at is null or nightly_reviewed_at < :dayStart)
              order by reviewed_at nulls first, created_at, id
              limit :seedLimit
            ), ids as (
              select id from seeds
              union
              select n.id from seeds a cross join lateral (
                select b.id from public.conversation_memories b
                where b.user_id = :userId and b.status = 'ready' and b.id <> a.id
                order by b.embedding operator(extensions.<=>) a.embedding
                limit :neighborLimit
              ) n
            )
            select m.* from public.conversation_memories m join ids on ids.id = m.id
            order by m.created_at, m.id""", nativeQuery = true)
    List<ConversationMemory> findMemoriesToReview(@Param("userId") UUID userId, @Param("dayStart") Instant dayStart,
            @Param("seedLimit") int seedLimit, @Param("neighborLimit") int neighborLimit);

    // 대화 요약에 아직 반영 안 된 묶음(30일 안 원문 있음, 사용자가 지운 기억의 묶음은 제외)을 오래된 순서로
    @Query(value = """
            select b.id from public.conversation_batches b
            where b.user_id = :userId
              and not exists (select 1 from public.chat_context_sources s where s.user_id = b.user_id and s.batch_id = b.id)
              and exists (
                select 1 from public.conversation_messages t
                where t.user_id = b.user_id and t.batch_id = b.id and t.created_at > :keptAfter)
              and not exists (
                select 1 from public.conversation_memories d
                where d.user_id = b.user_id and d.status = 'deleted'
                  and d.source_key = encode(sha256(convert_to('conversation:' || b.id::text, 'UTF8')), 'hex'))
            order by b.created_at, b.id
            limit :limit""", nativeQuery = true)
    List<UUID> findUnreflectedBatches(@Param("userId") UUID userId, @Param("keptAfter") Instant keptAfter, @Param("limit") int limit);

    @Query("select m from ConversationMemory m where m.userId = :userId and m.id in :ids")
    List<ConversationMemory> findByUserIdAndIdIn(@Param("userId") UUID userId, @Param("ids") Collection<UUID> ids);

    // 남아 있는 묶음 수(정리하는 동안 30일이 지나 지워졌는지 확인)
    @Query(value = "select count(*) from public.conversation_batches where user_id = :userId and id in (:batchIds)", nativeQuery = true)
    int countBatches(@Param("userId") UUID userId, @Param("batchIds") Collection<UUID> batchIds);

    // 합쳐진 기억 → 남길 기억 이력
    @Modifying
    @Query(value = """
            insert into public.memory_merge_sources (source_id, target_id)
            select s, :targetId from unnest(cast(:sourceIds as uuid[])) s
            on conflict do nothing""", nativeQuery = true)
    int addMergeSources(@Param("sourceIds") UUID[] sourceIds, @Param("targetId") UUID targetId);

    // 남길 기억에 합친 요약과 임베딩(pgvector)을 쓴다
    @Modifying
    @Query(value = """
            update public.conversation_memories
            set summary = :summary, summary_key_version = :summaryKeyVersion,
                embedding = cast(:embedding as extensions.vector), summary_model = :summaryModel,
                prompt_version = :promptVersion, updated_at = :now
            where id = :id and user_id = :userId""", nativeQuery = true)
    int writeMergedSummary(@Param("userId") UUID userId, @Param("id") UUID id, @Param("summary") String summary,
            @Param("summaryKeyVersion") int summaryKeyVersion, @Param("embedding") String embedding,
            @Param("summaryModel") String summaryModel, @Param("promptVersion") String promptVersion, @Param("now") Instant now);

    // 회원의 지우지 않은 기억을 모두 삭제 상태로
    @Modifying
    @Query(value = """
            update public.conversation_memories
            set status = 'deleted', summary = '', embedding = null, updated_at = :now
            where user_id = :userId and status <> 'deleted'""", nativeQuery = true)
    int markAllDeleted(@Param("userId") UUID userId, @Param("now") Instant now);

    // 합친 이력을 따라간다: 이 기억이 합쳐져 들어간 기억, 그 기억이 다시 합쳐져 들어간 기억, …
    @Query(value = """
            with recursive merged(id) as (
              select target_id from public.memory_merge_sources where source_id = :id
              union
              select s.target_id from public.memory_merge_sources s join merged on merged.id = s.source_id)
            select id from merged""", nativeQuery = true)
    List<UUID> findMergedInto(@Param("id") UUID id);

    // 합친 이력을 위로 끝까지 따라간 뒤(targets), 거기서 다시 아래로 끝까지 따라간(sources) 회원의 기억 키
    @Query(value = """
            with recursive targets(id) as (
              select cast(:id as uuid)
              union
              select s.target_id from public.memory_merge_sources s join targets on targets.id = s.source_id
            ), sources(id) as (
              select id from targets
              union
              select s.source_id from public.memory_merge_sources s join sources on sources.id = s.target_id)
            select m.source_key from public.conversation_memories m join sources on sources.id = m.id
            where m.user_id = :userId""", nativeQuery = true)
    List<String> findMergedSourceKeys(@Param("userId") UUID userId, @Param("id") UUID id);

    // 기억 키들 중 회원이 지운 기억의 것
    @Query("""
            select m.sourceKey from ConversationMemory m
            where m.userId = :userId and m.sourceKey in :sourceKeys
              and m.status = ur.here.memory.domain.enums.MemoryStatus.DELETED""")
    List<String> findDeletedSourceKeys(@Param("userId") UUID userId, @Param("sourceKeys") Collection<String> sourceKeys);

    // 삭제 상태로: 요약·임베딩을 비운다(행은 남겨 같은 묶음이 다시 요약되지 않게)
    @Modifying
    @Query(value = """
            update public.conversation_memories
            set status = 'deleted', summary = '', embedding = null, updated_at = :now
            where user_id = :userId and id in (:ids)""", nativeQuery = true)
    int markDeleted(@Param("userId") UUID userId, @Param("ids") Collection<UUID> ids, @Param("now") Instant now);

    // 정리에서 본 기억 표시. 새벽 정리면 새벽 정리 시각도
    @Modifying
    @Query(value = """
            update public.conversation_memories
            set reviewed_at = :now,
                nightly_reviewed_at = case when :nightly then cast(:now as timestamptz) else nightly_reviewed_at end
            where user_id = :userId and id in (:ids)""", nativeQuery = true)
    int markReviewed(@Param("userId") UUID userId, @Param("ids") Collection<UUID> ids, @Param("nightly") boolean nightly,
            @Param("now") Instant now);

    // 대화 요약에 반영한 묶음
    @Modifying
    @Query(value = """
            insert into public.chat_context_sources (user_id, batch_id)
            select :userId, b from unnest(cast(:batchIds as uuid[])) b
            on conflict do nothing""", nativeQuery = true)
    int addContextSources(@Param("userId") UUID userId, @Param("batchIds") UUID[] batchIds);
}
