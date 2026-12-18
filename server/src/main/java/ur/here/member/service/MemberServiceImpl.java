package ur.here.member.service;

import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.member.controller.port.MemberService;
import ur.here.member.domain.Member;
import ur.here.member.service.port.MemberRepository;

/**
 * 탈퇴 정리. 기준 기간은 Member에 있다(예전 DB 함수 finalize_withdrawals, purge_withdrawn_members와 같은 규칙).
 */
@Service
@RequiredArgsConstructor
public class MemberServiceImpl implements MemberService {

    private final MemberRepository memberRepository;
    private final Clock clock;

    /** 탈퇴 신청 7일이 지난 계정의 로그인을 막는다 */
    @Override
    @Transactional
    public int finalizeWithdrawals() {
        Instant now = clock.instant();
        Instant withdrawnBefore = Member.withdrawalFinalizedBefore(now);
        Instant bannedUntil = Member.bannedUntil(now);
        return memberRepository.banWithdrawnBefore(withdrawnBefore, now, bannedUntil);
    }

    /** 보관 기간이 끝난 탈퇴 계정과 데이터를 지운다 */
    @Override
    @Transactional
    public int deleteExpiredWithdrawnMembers() {
        Instant now = clock.instant();
        Instant withdrawnBefore = Member.purgeBefore(now);
        return memberRepository.deleteWithdrawnBefore(withdrawnBefore);
    }
}
