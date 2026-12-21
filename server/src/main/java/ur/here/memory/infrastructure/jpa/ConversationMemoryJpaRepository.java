package ur.here.memory.infrastructure.jpa;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ur.here.memory.domain.ConversationMemory;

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

    // 회원 단위 잠금(트랜잭션이 끝나면 풀림). Next의 기억 API와 같은 키를 써서 서로 겹치지 않는다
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
}
