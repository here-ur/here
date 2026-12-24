package ur.here.member.infrastructure;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.member.domain.Member;
import ur.here.member.infrastructure.jpa.MemberJpaRepository;
import ur.here.member.service.port.MemberRepository;

/**
 * 회원 포트 구현. DB에 닿지 못하면 계정 확인 실패로 알린다.
 */
@RequiredArgsConstructor
@Component
class MemberRepositoryImpl implements MemberRepository {

    private final MemberJpaRepository memberJpaRepository;

    @Override
    public Optional<Member> findByUserId(UUID userId) {
        try {
            return memberJpaRepository.findByUserId(userId);
        } catch (DataAccessException | TransactionException e) {
            throw new BusinessException(ErrorCode.ACCOUNT_CHECK_FAILED, e);
        }
    }

    @Override
    public Optional<Member> findWithLockByUserId(UUID userId) {
        return memberJpaRepository.findWithLockByUserId(userId);
    }

    @Override
    public boolean existsSocialAccount(UUID userId, Instant now) {
        return memberJpaRepository.existsSocialAccount(userId, now);
    }

    @Override
    public void saveIfAbsent(UUID userId, Instant joinedAt) {
        memberJpaRepository.insertIfAbsent(userId, joinedAt);
    }

    /** 탈퇴가 확정된 계정의 로그인을 막는다 */
    @Override
    public int banWithdrawnBefore(Instant withdrawnBefore, Instant now, Instant bannedUntil) {
        return memberJpaRepository.banWithdrawnBefore(withdrawnBefore, now, bannedUntil);
    }

    /** 보관 기간이 끝난 탈퇴 계정을 지운다 */
    @Override
    public int deleteWithdrawnBefore(Instant withdrawnBefore) {
        return memberJpaRepository.deleteWithdrawnBefore(withdrawnBefore);
    }
}
