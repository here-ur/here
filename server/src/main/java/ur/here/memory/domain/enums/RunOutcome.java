package ur.here.memory.domain.enums;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * 기억 정리 작업 한 번의 결과. DB에는 소문자 문자열로 저장된다(context_worker_runs.outcome).
 */
public enum RunOutcome {
    /** 정리를 저장함 */
    READY,
    /** 정리하지 못함(하루 실패 횟수에 들어감) */
    FAILED,
    /** DB에 허용된 값이지만 쓰지 않음(결과를 버리면 끝나지 않은 채 남아 시간 초과 실패로 셈) */
    SKIPPED;

    @Converter(autoApply = true)
    static class DbConverter implements AttributeConverter<RunOutcome, String> {

        /** enum → DB 문자열 */
        @Override
        public String convertToDatabaseColumn(RunOutcome outcome) {
            if (outcome == null) {
                return null;
            }
            return outcome.name().toLowerCase();
        }

        /** DB 문자열 → enum */
        @Override
        public RunOutcome convertToEntityAttribute(String value) {
            if (value == null) {
                return null;
            }
            return valueOf(value.toUpperCase());
        }
    }
}
