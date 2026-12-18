package ur.here.member.controller.port;

/**
 * 회원. 지금은 탈퇴 정리(확정, 보관 기간 뒤 삭제)만 있다.
 */
public interface MemberService {

    /** 탈퇴 신청 7일이 지난 계정의 로그인을 막는다. 막은 수를 돌려준다 */
    int finalizeWithdrawals();

    /** 탈퇴 확정 뒤 보관 기간(1년)이 끝난 계정과 데이터를 지운다. 지운 수를 돌려준다 */
    int deleteExpiredWithdrawnMembers();
}
