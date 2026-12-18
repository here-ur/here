package ur.here.memory.service;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import ur.here.common.domain.EncryptedField;
import ur.here.common.service.port.FieldCipher;
import ur.here.memory.domain.dto.BatchMessage;
import ur.here.memory.domain.dto.EncryptedContent;
import ur.here.memory.domain.enums.SummaryTable;

/**
 * 회원 한 명의 대화 원문·기억 요약을 암호화·복호화한다(Next의 userCipher와 같은 aad).
 * aad에 회원 ID가 들어가므로, 요청한 회원(또는 작업이 맡은 행의 회원) 기준으로만 만든다.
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

    /** 대화 원문을 푼다(키 버전 0은 예전 평문) */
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

    /** 요약을 푼다. 빈 값은 빈 요약 */
    public String decryptSummary(SummaryTable table, String value, int keyVersion) {
        if (value.isEmpty()) {
            return "";
        }
        return fieldCipher.decrypt(value, keyVersion, summaryAad(table));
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
