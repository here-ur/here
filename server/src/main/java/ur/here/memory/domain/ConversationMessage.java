package ur.here.memory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.common.jpa.AssignedIdEntity;
import ur.here.memory.domain.dto.EncryptedContent;
import ur.here.memory.domain.enums.MessageRole;

/**
 * 계정에 저장된 대화 원문 한 줄(conversation_messages).
 * 원문 ID는 앱이 만들어 보내므로 (회원 ID, 원문 ID) 복합키를 쓴다(DB PK와 같음). 원문 ID만 PK로 쓰면 다른 회원의 원문을 덮어쓸 수 있다.
 * 내용(content)은 암호문 그대로 읽는다. 복호화는 MemoryCipher가 한다(aad에 회원 ID가 들어가 JPA 컨버터로 처리할 수 없음).
 */
@Entity
@Table(name = "conversation_messages")
@IdClass(ConversationMessage.Key.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class ConversationMessage extends AssignedIdEntity<ConversationMessage.Key> {

    /** 대화 원문 보관 기간(개인정보 처리방침과 같아야 함). 지나면 지운다 */
    public static final Duration KEEP_FOR = Duration.ofDays(30);

    @Id
    private UUID id;

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "batch_id")
    private UUID batchId;

    private MessageRole role;

    /** 암호화된 내용(키 버전 0이면 예전 평문) */
    private String content;

    @Column(name = "created_at")
    private Instant createdAt;

    /** 서버가 받은 시각 */
    @Column(name = "received_at")
    private Instant receivedAt;

    /** 내용을 암호화한 키 버전(0이면 암호화 전 예전 행) */
    @Column(name = "content_key_version")
    private short contentKeyVersion;

    /** 내용의 해시(같은 원문 중복 저장 확인용) */
    @Column(name = "content_hash")
    private String contentHash;

    /** 이 시각 이후(초과)에 만든 원문만 요약에 쓴다(보관 기간 안) */
    public static Instant keptAfter(Instant now) {
        return now.minus(KEEP_FOR);
    }

    /** 이 시각 이전(포함)에 만든 대화 원문은 보관 기간이 끝났다 */
    public static Instant expiredAtOrBefore(Instant now) {
        return now.minus(KEEP_FOR);
    }

    private ConversationMessage(ConversationBatch batch, UUID id, MessageRole role, Instant createdAt,
            EncryptedContent encryptedContent, Instant receivedAt) {
        this.userId = batch.getUserId();
        this.batchId = batch.getBatchId();
        this.id = id;
        this.role = role;
        this.createdAt = createdAt;
        this.content = encryptedContent.getContent();
        this.contentKeyVersion = (short) encryptedContent.getKeyVersion();
        this.contentHash = encryptedContent.getHash();
        this.receivedAt = receivedAt;
    }

    /** 묶음에 담긴 새 원문. createdAt은 말한 시각(앱 기준), receivedAt은 서버가 받은 시각 */
    public static ConversationMessage create(ConversationBatch batch, UUID id, MessageRole role, Instant createdAt,
            EncryptedContent encryptedContent, Instant receivedAt) {
        return new ConversationMessage(batch, id, role, createdAt, encryptedContent, receivedAt);
    }

    /** 다시 받은 원문이 저장된 것과 같은지. 암호화 전 예전 행에는 해시가 없어 말한 사람과 시각만 본다 */
    public boolean isSameAs(MessageRole role, Instant createdAt, String contentHash) {
        boolean sameContent = this.contentHash == null || this.contentHash.equals(contentHash);
        return this.role == role && this.createdAt.equals(createdAt) && sameContent;
    }

    /** 앱이 만든 원문 ID */
    public UUID getMessageId() {
        return id;
    }

    @Override
    public Key getId() {
        return new Key(userId, id);
    }

    /** 기본키(회원 ID + 원문 ID) */
    @Getter
    @EqualsAndHashCode
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private UUID userId;
        private UUID id;
    }
}
