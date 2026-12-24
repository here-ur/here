package ur.here.member.domain.dto;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.member.domain.enums.Gender;

/** 회원이 적은 성별·생년월일. 생년월일이 로그에 찍히지 않게 toString을 만들지 않는다 */
@Getter
@NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
public class BasicsRequest {

    @NotNull
    private Gender gender;

    /** 1999-01-01 형식 */
    @NotNull
    private LocalDate birthDate;
}
