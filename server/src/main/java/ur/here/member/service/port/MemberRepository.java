package ur.here.member.service.port;

import java.util.Optional;
import java.util.UUID;
import ur.here.member.domain.Member;

/**
 * 회원을 읽는 포트. 구현은 infrastructure의 MemberRepositoryImpl(JPA)다.
 * 조회 자체가 실패하면 BusinessException(ACCOUNT_CHECK_FAILED)을 던진다(회원이 없는 것과 구분하기 위해).
 */
public interface MemberRepository {

    Optional<Member> findByUserId(UUID userId);
}
