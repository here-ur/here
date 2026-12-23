package ur.here;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;
import org.springframework.test.context.TestPropertySource;
import ur.here.common.crypto.EncryptedField;
import ur.here.common.crypto.TestCiphers;
import ur.here.memory.domain.dto.EncryptedContent;
import ur.here.memory.domain.enums.SummaryTable;
import ur.here.memory.service.MemoryCipher;

/**
 * 기억 기능이 켜진 서버에서 API를 부르는 테스트의 공통 준비: 암호화 키, 동의·대화·기억 넣기.
 */
@TestPropertySource(properties = {
        "here.memory.enabled=true",
        "here.crypto.current-key-version=1",
        "here.crypto.keys.1=" + TestCiphers.KEY_1,
        "here.crypto.hmac-key=" + TestCiphers.HMAC_KEY
})
abstract class MemoryApiDbTest extends ApiDbTest {

    protected MemoryCipher cipherOf(UUID owner) {
        return MemoryCipher.of(TestCiphers.vectorKeys(), owner);
    }

    protected EncryptedField encryptSummary(UUID owner, String summary) {
        return cipherOf(owner).encryptSummary(SummaryTable.CONVERSATION_MEMORIES, summary);
    }

    protected void insertConsent(UUID owner, String version) {
        ADMIN.sql("""
                insert into public.privacy_consents (user_id, version, privacy_accepted, sensitive_accepted)
                values (:u, :v, true, true)""")
                .param("u", owner).param("v", version).update();
    }

    /** 앱처럼 회원 키로 암호화해 넣는다 */
    protected UUID insertMessage(UUID owner, String role, String content, Instant createdAt) {
        UUID id = UUID.randomUUID();
        UUID batchId = UUID.randomUUID();
        EncryptedContent encrypted = cipherOf(owner).encryptContent(content);
        ADMIN.sql("insert into public.conversation_batches (user_id, id) values (:u, :id)")
                .param("u", owner).param("id", batchId).update();
        ADMIN.sql("""
                insert into public.conversation_messages (user_id, id, batch_id, role, content, created_at, content_key_version, content_hash)
                values (:u, :id, :b, :role, :content, :at, :v, :hash)""")
                .param("u", owner).param("id", id).param("b", batchId).param("role", role)
                .param("content", encrypted.getContent()).param("at", Timestamp.from(createdAt))
                .param("v", encrypted.getKeyVersion()).param("hash", encrypted.getHash())
                .update();
        return id;
    }

    protected UUID insertReadyMemory(UUID owner, String summary, Instant at) {
        UUID id = UUID.randomUUID();
        EncryptedField encrypted = encryptSummary(owner, summary);
        ADMIN.sql("""
                insert into public.conversation_memories
                  (id, user_id, source_key, status, summary, summary_key_version, embedding, created_at, updated_at)
                values (:id, :u, repeat(replace(cast(:id as text), '-', ''), 2), 'ready', :s, :v, '[1]', :at, :at)""")
                .param("id", id).param("u", owner).param("s", encrypted.getValue()).param("v", encrypted.getKeyVersion())
                .param("at", Timestamp.from(at)).update();
        return id;
    }

    /** 요약이 없는 기억 행 */
    protected UUID insertMemory(UUID owner, String status, Instant at) {
        UUID id = UUID.randomUUID();
        ADMIN.sql("""
                insert into public.conversation_memories (id, user_id, source_key, status, created_at, updated_at)
                values (:id, :u, repeat(replace(cast(:id as text), '-', ''), 2), :s, :at, :at)""")
                .param("id", id).param("u", owner).param("s", status).param("at", Timestamp.from(at)).update();
        return id;
    }

    /** 뜻으로 찾을 수 있는 기억 */
    protected void saveMemory(UUID owner, String summary, float[] embedding) {
        UUID memoryId = insertReadyMemory(owner, summary, NOW);
        String vector = Arrays.toString(embedding);
        ADMIN.sql("update public.conversation_memories set embedding = cast(:e as extensions.vector) where id = :id")
                .param("e", vector).param("id", memoryId).update();
    }
}
