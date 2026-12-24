package ur.here.member.service.port;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import ur.here.member.domain.Member;

/**
 * 회원을 읽는 포트. 구현은 infrastructure의 MemberRepositoryImpl(JPA)다.
 * 조회 자체가 실패하면 BusinessException(ACCOUNT_CHECK_FAILED)을 던진다(회원이 없는 것과 구분하기 위해).
 */
public interface MemberRepository {

    Optional<Member> findByUserId(UUID userId);

    /** 고치려고 읽는다. 트랜잭션이 끝날 때까지 같은 회원을 다른 곳에서 고치지 못한다 */
    Optional<Member> findWithLockByUserId(UUID userId);

    /** 카카오나 구글로 확인됐고 지금 차단되지 않은 로그인 계정인지 */
    boolean existsSocialAccount(UUID userId, Instant now);

    /** 회원으로 넣는다. 이미 있으면 그대로 둔다 */
    void saveIfAbsent(UUID userId, Instant joinedAt);

    /** withdrawnBefore 이전(포함)에 탈퇴를 신청했고 아직 차단되지 않은 계정의 로그인을 bannedUntil까지 막는다. 막은 수를 돌려준다 */
    int banWithdrawnBefore(Instant withdrawnBefore, Instant now, Instant bannedUntil);

    /** withdrawnBefore 이전(포함)에 탈퇴를 신청한 계정을 지운다(회원과 회원 데이터는 외래키로 함께 지워짐). 지운 수를 돌려준다 */
    int deleteWithdrawnBefore(Instant withdrawnBefore);
}
