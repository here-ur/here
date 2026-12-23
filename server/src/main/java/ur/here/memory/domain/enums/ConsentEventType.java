package ur.here.memory.domain.enums;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * 동의 이력의 종류. DB에는 소문자로 저장한다.
 */
public enum ConsentEventType {

    /** 이력을 쌓기 시작할 때 옮겨 둔 그때의 동의 상태 */
    SNAPSHOT,
    ACCEPTED,
    REVOKED;

    @Converter(autoApply = true)
    static class DbConverter implements AttributeConverter<ConsentEventType, String> {

        @Override
        public String convertToDatabaseColumn(ConsentEventType type) {
            return type == null ? null : type.name().toLowerCase();
        }

        @Override
        public ConsentEventType convertToEntityAttribute(String value) {
            return value == null ? null : ConsentEventType.valueOf(value.toUpperCase());
        }
    }
}
