package ur.here.member.domain.enums;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * 성별. DB에는 소문자 문자열로 저장된다(members.gender). 비어 있으면 아직 묻지 않은 회원.
 */
public enum Gender {
    @JsonProperty("female") FEMALE,
    @JsonProperty("male") MALE,
    @JsonProperty("undisclosed") UNDISCLOSED;

    @Converter(autoApply = true)
    static class DbConverter implements AttributeConverter<Gender, String> {

        /** enum → DB 문자열 */
        @Override
        public String convertToDatabaseColumn(Gender gender) {
            if (gender == null) {
                return null;
            }
            return gender.name().toLowerCase();
        }

        /** DB 문자열 → enum */
        @Override
        public Gender convertToEntityAttribute(String value) {
            if (value == null) {
                return null;
            }
            return valueOf(value.toUpperCase());
        }
    }
}
