package ur.here.member.controller.port;

import java.util.UUID;
import ur.here.member.domain.dto.BasicsRequest;
import ur.here.member.domain.dto.MemberStatusResult;

/**
 * 가입과 탈퇴, 회원 정보(성별·생년월일, 친구용 이름).
 */
public interface MemberAccountService {

    /** 로그인한 계정이 회원인지, 탈퇴를 신청했는지 */
    MemberStatusResult findStatus(UUID userId);

    /** 카카오·구글로 확인된 계정을 회원으로 만든다. 이미 회원이면 그대로 둔다. 가입할 수 없는 계정이면 false */
    boolean register(UUID userId);

    /** 탈퇴를 신청한다. 이미 신청했으면 처음 신청한 시각을 그대로 둔다 */
    void withdraw(UUID userId);

    /** 유예기간 안의 탈퇴를 취소한다 */
    void cancelWithdrawal(UUID userId);

    /** 성별·생년월일을 저장한다. 만 14세 미만이면 저장하지 않는다 */
    void saveBasics(UUID userId, BasicsRequest basicsRequest);

    /** 친구 목록에 보이는 이름을 바꾼다. 비어 있으면 지운다 */
    void changeDisplayName(UUID userId, String displayName);
}
