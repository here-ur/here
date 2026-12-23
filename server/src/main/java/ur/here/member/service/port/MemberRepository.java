package ur.here.member.service.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ur.here.member.domain.Member;
import ur.here.member.domain.dto.CompanionProfile;

/**
 * 회원을 읽는 포트. 구현은 infrastructure의 MemberRepositoryImpl(JPA)다.
 * 조회 자체가 실패하면 BusinessException(ACCOUNT_CHECK_FAILED)을 던진다(회원이 없는 것과 구분하기 위해).
 */
public interface MemberRepository {

    Optional<Member> findByUserId(UUID userId);

    /** withdrawnBefore 이전(포함)에 탈퇴를 신청했고 아직 차단되지 않은 계정의 로그인을 bannedUntil까지 막는다. 막은 수를 돌려준다 */
    int banWithdrawnBefore(Instant withdrawnBefore, Instant now, Instant bannedUntil);

    /** withdrawnBefore 이전(포함)에 탈퇴를 신청한 계정을 지운다(회원과 회원 데이터는 외래키로 함께 지워짐). 지운 수를 돌려준다 */
    int deleteWithdrawnBefore(Instant withdrawnBefore);

    /** 회원이 정한 캐릭터 이름과 자기 이름. 정하지 않은 이름은 뺀다 */
    List<String> findProfileNames(UUID userId);

    /** 캐릭터 만나기에서 정한 것. 저장한 것이 없으면 기본값 */
    CompanionProfile findCompanionProfile(UUID userId);
}
