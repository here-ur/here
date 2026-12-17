package ur.here.voice.domain.enums;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * 통화 상태. DB에는 소문자 문자열로 저장된다(voice_usage_sessions.state).
 */
public enum VoiceCallState {
    RESERVED, CREATING, ACTIVE, CLOSING, CLOSED, CANCELLED;

    /** DB에 저장하는 값(소문자) */
    String dbValue() {
        return name().toLowerCase();
    }

    @Converter(autoApply = true)
    static class DbConverter implements AttributeConverter<VoiceCallState, String> {

        /** enum → DB 문자열 */
        @Override
        public String convertToDatabaseColumn(VoiceCallState state) {
            if (state == null) {
                return null;
            }
            return state.dbValue();
        }

        /** DB 문자열 → enum */
        @Override
        public VoiceCallState convertToEntityAttribute(String value) {
            if (value == null) {
                return null;
            }
            return valueOf(value.toUpperCase());
        }
    }
}
