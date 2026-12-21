package ur.here.memory.domain.enums;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * 기억 행 상태. DB에는 소문자 문자열로 저장된다(conversation_memories.status).
 */
public enum MemoryStatus {
    /** 요약하는 중(작업 번호가 붙어 있음, 처리 제한 시간 2분) */
    PENDING,
    /** 요약과 임베딩이 저장됨 */
    READY,
    /** 남길 내용이 없음 */
    SKIPPED,
    /** 요약하지 못함(때가 되면 다시 시도) */
    FAILED,
    /** 사용자가 지움 */
    DELETED;

    @Converter(autoApply = true)
    static class DbConverter implements AttributeConverter<MemoryStatus, String> {

        /** enum → DB 문자열 */
        @Override
        public String convertToDatabaseColumn(MemoryStatus status) {
            if (status == null) {
                return null;
            }
            return status.name().toLowerCase();
        }

        /** DB 문자열 → enum */
        @Override
        public MemoryStatus convertToEntityAttribute(String value) {
            if (value == null) {
                return null;
            }
            return valueOf(value.toUpperCase());
        }
    }
}
