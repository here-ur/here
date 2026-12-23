package ur.here.memory.domain.enums;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.Optional;

/**
 * 대화 원문을 누가 말했는지. DB에는 소문자 문자열로 저장된다(conversation_messages.role).
 */
public enum MessageRole {
    USER, ASSISTANT;

    /** 요청에 적힌 값("user", "assistant")을 찾는다. 모르는 값이면 비어 있다 */
    public static Optional<MessageRole> find(String text) {
        for (MessageRole role : values()) {
            if (role.name().toLowerCase().equals(text)) {
                return Optional.of(role);
            }
        }
        return Optional.empty();
    }

    @Converter(autoApply = true)
    static class DbConverter implements AttributeConverter<MessageRole, String> {

        /** enum → DB 문자열 */
        @Override
        public String convertToDatabaseColumn(MessageRole role) {
            if (role == null) {
                return null;
            }
            return role.name().toLowerCase();
        }

        /** DB 문자열 → enum */
        @Override
        public MessageRole convertToEntityAttribute(String value) {
            if (value == null) {
                return null;
            }
            return valueOf(value.toUpperCase());
        }
    }
}
