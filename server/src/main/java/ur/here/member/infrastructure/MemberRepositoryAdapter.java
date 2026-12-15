package ur.here.member.infrastructure;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import ur.here.global.db.MemberScope;
import ur.here.global.error.BusinessException;
import ur.here.global.error.ErrorCode;
import ur.here.member.domain.Member;
import ur.here.member.domain.MemberRepository;

/**
 * 회원 포트 구현. 회원 권한으로 읽으므로 RLS에 따라 본인 행만 보인다.
 */
@Component
class MemberRepositoryAdapter implements MemberRepository {

    // Next의 requireMember와 같은 5초 제한
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final MemberScope memberScope;
    private final MemberJpaRepository memberJpaRepository;

    MemberRepositoryAdapter(MemberScope memberScope, MemberJpaRepository memberJpaRepository) {
        this.memberScope = memberScope;
        this.memberJpaRepository = memberJpaRepository;
    }

    @Override
    public Optional<Member> findByUserId(UUID userId) {
        try {
            return memberScope.asMember(userId, TIMEOUT, () -> memberJpaRepository.findById(userId));
        } catch (DataAccessException | TransactionException e) {
            throw new BusinessException(ErrorCode.ACCOUNT_CHECK_FAILED, e);
        }
    }
}
