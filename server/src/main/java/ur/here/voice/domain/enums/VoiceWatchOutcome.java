package ur.here.voice.domain.enums;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * 감시가 끝난 이유. CLOSED: 통화가 닫힌 걸 확인함. FAILED: 확인하지 못함(통화는 '끊는 중'으로 남아 다음 감시자가 다시 끊는다).
 * DB의 handoff 값은 예전 Vercel 이어달리기용이라 쓰지 않는다.
 */
public enum VoiceWatchOutcome {
    CLOSED, FAILED;

    @Converter(autoApply = true)
    static class DbConverter implements AttributeConverter<VoiceWatchOutcome, String> {

        /** enum → DB 문자열 */
        @Override
        public String convertToDatabaseColumn(VoiceWatchOutcome outcome) {
            if (outcome == null) {
                return null;
            }
            return outcome.name().toLowerCase();
        }

        /** DB 문자열 → enum(예전 handoff 값은 null) */
        @Override
        public VoiceWatchOutcome convertToEntityAttribute(String value) {
            if (value == null || value.equals("handoff")) {
                return null; // 예전 기록
            }
            return valueOf(value.toUpperCase());
        }
    }
}
