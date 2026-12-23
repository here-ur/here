package ur.here.member.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.member.controller.port.MemberService;
import ur.here.member.domain.Member;
import ur.here.member.domain.dto.CompanionProfile;
import ur.here.member.service.port.MemberRepository;

/**
 * 탈퇴 정리와 이름 조회. 탈퇴 기준 기간은 Member에 있다(예전 DB 함수 finalize_withdrawals, purge_withdrawn_members와 같은 규칙).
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

    /** 캐릭터 이름과 회원이 정한 자기 이름 */
    @Override
    @Transactional(readOnly = true)
    public List<String> findProfileNames(UUID userId) {
        return memberRepository.findProfileNames(userId);
    }

    /** 캐릭터 만나기에서 정한 이름, 대화 방식, 질문의 답 */
    @Override
    @Transactional(readOnly = true)
    public CompanionProfile findCompanionProfile(UUID userId) {
        return memberRepository.findCompanionProfile(userId);
    }
}
