package ur.here.member.domain.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 로그인한 계정의 가입 상태. 앱은 이 값으로 다음 화면을 정한다 */
@Getter
@RequiredArgsConstructor
public enum MemberStatus {

    /** 로그인은 했지만 아직 회원이 아님 */
    NOT_REGISTERED("not_registered"),
    MEMBER("member"),
    /** 탈퇴를 신청했고 아직 취소할 수 있음 */
    WITHDRAWAL_PENDING("withdrawal_pending"),
    /** 탈퇴가 확정됨 */
    WITHDRAWN("withdrawn");

    /** 응답에 쓰는 값 */
    private final String code;
}
