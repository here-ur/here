package ur.here.member.domain.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 친구 목록에 보일 이름. 빈 이름이면 지운다 */
@Getter
@NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
public class DisplayNameRequest {

    @NotNull
    private String name;
}
