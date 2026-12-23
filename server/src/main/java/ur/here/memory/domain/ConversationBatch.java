package ur.here.memory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.common.jpa.AssignedIdEntity;

/**
 * 앱이 한 번에 보낸 대화 묶음(conversation_batches). 멱등 처리를 위해 원문 해시(fingerprint)를 함께 저장한다.
 */
@Entity
@Table(name = "conversation_batches")
@IdClass(ConversationBatch.Key.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class ConversationBatch extends AssignedIdEntity<ConversationBatch.Key> {

    /** 암호화 전에 만든 예전 지문(md5)의 길이. 지금 지문과 견줄 수 없다 */
    private static final int OLD_FINGERPRINT_LENGTH = 32;

    @Id
    private UUID id;

    @Id
    @Column(name = "user_id")
    private UUID userId;

    /** 묶음 원문의 HMAC-SHA256 해시. 같은 묶음 ID로 재요청이 오면 내용이 같은지 비교한다 */
    private String fingerprint;

    @Column(name = "created_at")
    private Instant createdAt;

    private ConversationBatch(UUID userId, UUID id, String fingerprint, Instant now) {
        this.userId = userId;
        this.id = id;
        this.fingerprint = fingerprint;
        this.createdAt = now;
    }

    public static ConversationBatch create(UUID userId, UUID id, String fingerprint, Instant now) {
        return new ConversationBatch(userId, id, fingerprint, now);
    }

    /** 다시 받은 묶음이 저장된 것과 같은지. 예전 지문은 견줄 수 없어 같은 것으로 본다 */
    public boolean isSameAs(String fingerprint) {
        return this.fingerprint.length() == OLD_FINGERPRINT_LENGTH || this.fingerprint.equals(fingerprint);
    }

    /** 앱이 만든 묶음 ID */
    public UUID getBatchId() {
        return id;
    }

    @Override
    public Key getId() {
        return new Key(userId, id);
    }

    /** 기본키(회원 ID + 묶음 ID) */
    @Getter
    @EqualsAndHashCode
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private UUID userId;
        private UUID id;
    }
}
