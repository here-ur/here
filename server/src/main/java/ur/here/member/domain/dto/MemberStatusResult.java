package ur.here.member.domain.dto;

import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.member.domain.Member;
import ur.here.member.domain.enums.MemberStatus;

/** 로그인한 계정의 가입 상태 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class MemberStatusResult {

    private final MemberStatus status;
    /** 탈퇴를 취소할 수 있는 마지막 때. 탈퇴 유예 중일 때만 있다 */
    private final Instant withdrawalDeadline;
    /** 성별·생년월일을 물어야 하는지 */
    private final boolean basicsNeeded;

    public static MemberStatusResult notRegistered() {
        return new MemberStatusResult(MemberStatus.NOT_REGISTERED, null, false);
    }

    public static MemberStatusResult of(Member member, Instant now) {
        MemberStatus status = member.statusAt(now);
        Instant deadline = status == MemberStatus.WITHDRAWAL_PENDING ? member.withdrawalDeadline() : null;
        return new MemberStatusResult(status, deadline, member.needsBasics());
    }
}
