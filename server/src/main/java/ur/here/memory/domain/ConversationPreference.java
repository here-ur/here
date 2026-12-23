package ur.here.memory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import ur.here.common.crypto.EncryptedField;
import ur.here.common.jpa.AssignedIdEntity;
import ur.here.memory.domain.enums.PreferenceKey;
import ur.here.memory.domain.enums.PreferenceKind;

/**
 * 대화에서 배운 선호의 근거(conversation_preferences). 직접 말한 설정은 항목마다 한 줄, 반응은 한국 날짜마다 한 줄이다.
 */
@Entity
@Table(name = "conversation_preferences")
@IdClass(ConversationPreference.Key.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class ConversationPreference extends AssignedIdEntity<ConversationPreference.Key> {

    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
    /** 직접 말한 설정의 bucket 값. DB에는 -infinity로 저장된다 */
    private static final LocalDate EXPLICIT_BUCKET = LocalDate.MIN;

    @Id
    @Column(name = "user_id")
    private UUID userId;

    /** PreferenceKey의 code. 기본키에는 변환기를 쓸 수 없어 글자로 둔다 */
    @Id
    private String preference;

    /** 반응을 말한 한국 날짜. 직접 말한 설정이면 EXPLICIT_BUCKET */
    @Id
    @JdbcTypeCode(SqlTypes.LOCAL_DATE)
    private LocalDate bucket;

    /** 근거가 된 원문 */
    @Column(name = "source_id")
    private UUID sourceId;

    /** 근거가 된 원문의 대화 묶음 */
    @Column(name = "source_batch")
    private UUID sourceBatch;

    /** 근거가 된 말을 한 시각 */
    @Column(name = "source_at")
    private Instant sourceAt;

    /** 선호 값(암호화됨). 비어 있으면 기억을 지우면서 함께 지운 선호다 */
    @Column(name = "encrypted_value")
    private String encryptedValue;

    @Column(name = "key_version")
    private Short keyVersion;

    private ConversationPreference(ConversationMessage message, PreferenceKey preferenceKey, PreferenceKind kind) {
        this.userId = message.getUserId();
        this.preference = preferenceKey.getCode();
        this.bucket = bucketOf(message, kind);
    }

    public static ConversationPreference create(ConversationMessage message, PreferenceKey preferenceKey,
            PreferenceKind kind, EncryptedField encryptedPreference) {
        ConversationPreference conversationPreference = new ConversationPreference(message, preferenceKey, kind);
        conversationPreference.replace(message, encryptedPreference);
        return conversationPreference;
    }

    /** 이 원문에서 배운 선호가 들어갈 행의 기본키 */
    static Key keyOf(ConversationMessage message, PreferenceKey preferenceKey, PreferenceKind kind) {
        LocalDate bucket = bucketOf(message, kind);
        return new Key(message.getUserId(), preferenceKey.getCode(), bucket);
    }

    private static LocalDate bucketOf(ConversationMessage message, PreferenceKind kind) {
        if (kind == PreferenceKind.EXPLICIT) {
            return EXPLICIT_BUCKET;
        }
        return koreanDayOf(message.getCreatedAt());
    }

    static LocalDate koreanDayOf(Instant time) {
        return LocalDate.ofInstant(time, KOREA);
    }

    /** 더 나중에 한 말로 바꾼다 */
    void replace(ConversationMessage message, EncryptedField encryptedPreference) {
        this.sourceId = message.getMessageId();
        this.sourceBatch = message.getBatchId();
        this.sourceAt = message.getCreatedAt();
        this.encryptedValue = encryptedPreference.getValue();
        this.keyVersion = (short) encryptedPreference.getKeyVersion();
    }

    /** 값만 지운다. 행은 남겨서 늦게 다시 온 같은 말이 선호를 되살리지 못하게 한다 */
    public void forget() {
        this.encryptedValue = null;
        this.keyVersion = null;
    }

    public boolean hasValue() {
        return encryptedValue != null;
    }

    public PreferenceKind getKind() {
        return bucket.equals(EXPLICIT_BUCKET) ? PreferenceKind.EXPLICIT : PreferenceKind.FEEDBACK;
    }

    boolean isExplicit() {
        return getKind() == PreferenceKind.EXPLICIT;
    }

    boolean isAbout(PreferenceKey preferenceKey) {
        return preference.equals(preferenceKey.getCode());
    }

    public MessagePosition getPosition() {
        return MessagePosition.of(sourceId, sourceAt);
    }

    @Override
    public Key getId() {
        return new Key(userId, preference, bucket);
    }

    /** 기본키(회원 ID + 항목 + 날짜) */
    @Getter
    @EqualsAndHashCode
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private UUID userId;
        private String preference;
        private LocalDate bucket;
    }
}
