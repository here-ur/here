package ur.here.member.controller.port;

import java.util.List;
import java.util.UUID;
import ur.here.member.domain.dto.CompanionProfile;

/**
 * 서버 안에서 쓰는 회원 기능: 탈퇴 정리(확정, 보관 기간 뒤 삭제)와 정한 이름 조회.
 * 앱이 부르는 가입·탈퇴는 MemberAccountService, 프로필은 MemberProfileService에 있다.
 */
public interface MemberService {

    /** 탈퇴 신청 7일이 지난 계정의 로그인을 막는다. 막은 수를 돌려준다 */
    int finalizeWithdrawals();

    /** 탈퇴 확정 뒤 보관 기간(1년)이 끝난 계정과 데이터를 지운다. 지운 수를 돌려준다 */
    int deleteExpiredWithdrawnMembers();

    /** 회원이 정한 캐릭터 이름과 자기 이름. 정하지 않은 이름은 뺀다 */
    List<String> findProfileNames(UUID userId);

    /** 캐릭터 만나기에서 정한 이름, 대화 방식, 질문의 답. 저장한 것이 없으면 기본값 */
    CompanionProfile findCompanionProfile(UUID userId);
}
