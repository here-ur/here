package ur.here.memory.service;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import ur.here.common.crypto.EncryptedField;
import ur.here.common.crypto.FieldCipher;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.domain.dto.BatchMessage;
import ur.here.memory.domain.dto.EncryptedContent;
import ur.here.memory.domain.enums.PreferenceKey;
import ur.here.memory.domain.enums.PreferenceKind;
import ur.here.memory.domain.enums.SummaryTable;

/**
 * 회원 한 명의 대화 원문·기억 요약을 암호화·복호화한다(Next의 userCipher와 같은 aad).
 * aad에 회원 ID가 들어가므로, 요청한 회원(또는 작업이 처리하는 행의 회원) 기준으로만 만든다.
 */
public final class MemoryCipher {

    private final FieldCipher fieldCipher;
    private final String userId;
    private final String contentAad;

    private MemoryCipher(FieldCipher fieldCipher, String userId) {
        this.fieldCipher = fieldCipher;
        this.userId = userId;
        this.contentAad = aad("conversation_messages", "content");
    }

    public static MemoryCipher of(FieldCipher fieldCipher, UUID userId) {
        Objects.requireNonNull(userId, "userId");
        // UUID.toString()은 소문자라 Next의 aad(소문자 회원 ID)와 같다
        return new MemoryCipher(fieldCipher, userId.toString());
    }

    /** 대화 원문 한 건: 암호문, 키 버전, 원문 해시 */
    public EncryptedContent encryptContent(String plain) {
        EncryptedField encrypted = fieldCipher.encrypt(plain, contentAad);
        String hash = fieldCipher.contentHash(plain);
        return EncryptedContent.of(encrypted.getValue(), encrypted.getKeyVersion(), hash);
    }

    /** 대화 원문 복호화(키 버전 0은 예전 평문) */
    public String decryptContent(String value, int keyVersion) {
        return fieldCipher.decrypt(value, keyVersion, contentAad);
    }

    /** 요약을 암호화한다. 빈 요약은 "지움"이라 암호화하지 않고 키 버전 0으로 둔다 */
    public EncryptedField encryptSummary(SummaryTable table, String plain) {
        if (plain.isEmpty()) {
            return EncryptedField.of("", 0);
        }
        return fieldCipher.encrypt(plain, summaryAad(table));
    }

    /** 요약 복호화. 빈 값은 빈 요약 */
    public String decryptSummary(SummaryTable table, String value, int keyVersion) {
        if (value.isEmpty()) {
            return "";
        }
        return fieldCipher.decrypt(value, keyVersion, summaryAad(table));
    }

    /** 저장된 원문과 같은 말인지 비교할 해시 */
    public String contentHash(String plain) {
        return fieldCipher.contentHash(plain);
    }

    /** 선호 값을 암호화한다. 항목·종류·근거 원문이 aad에 들어가 다른 행으로 옮기면 풀리지 않는다 */
    public EncryptedField encryptPreference(PreferenceKey preferenceKey, PreferenceKind kind, UUID sourceId, String plain) {
        String preferenceAad = preferenceAad(preferenceKey, kind, sourceId);
        return fieldCipher.encrypt(plain, preferenceAad);
    }

    /** 선호 값 복호화. 선호에는 예전 평문(키 버전 0)이 없다 */
    public String decryptPreference(PreferenceKey preferenceKey, PreferenceKind kind, UUID sourceId, String value,
            int keyVersion) {
        if (keyVersion < 1) {
            throw new BusinessException(ErrorCode.DATA_DECRYPT_FAILED);
        }
        String preferenceAad = preferenceAad(preferenceKey, kind, sourceId);
        return fieldCipher.decrypt(value, keyVersion, preferenceAad);
    }

    private String preferenceAad(PreferenceKey preferenceKey, PreferenceKind kind, UUID sourceId) {
        String column = String.join(".", "value", preferenceKey.getCode(), kind.getCode(), sourceId.toString());
        return aad("conversation_preferences", column);
    }

    /** 원문 기준 배치 지문(순서 포함). 암호문은 매번 달라도 같은 배치를 다시 보내면 같은 값이 나온다 */
    public String batchFingerprint(List<BatchMessage> messages) {
        List<String> lines = messages.stream()
                .map(message -> String.join("\u0000", message.getId(), message.getRole(), message.getAt(), message.getContent()))
                .map(fieldCipher::contentHash)
                .toList();
        String joined = String.join("\n", lines);
        return fieldCipher.contentHash(joined);
    }

    private String summaryAad(SummaryTable table) {
        return aad(table.tableName(), "summary");
    }

    /** "<표>.<열>:<회원 ID>" */
    private String aad(String table, String column) {
        return table + "." + column + ":" + userId;
    }
}
