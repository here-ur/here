package ur.here.member.controller.response;

import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.member.domain.dto.MemberStatusResult;

/** 가입 상태. withdrawalDeadline은 탈퇴 유예 중일 때만 있고 아니면 null이다 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class MemberStatusResponse {

    private final String status;
    private final Instant withdrawalDeadline;
    private final boolean basicsNeeded;

    public static MemberStatusResponse from(MemberStatusResult result) {
        String status = result.getStatus().getCode();
        return new MemberStatusResponse(status, result.getWithdrawalDeadline(), result.isBasicsNeeded());
    }
}
