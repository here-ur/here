package ur.here.member.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.auth.controller.port.LoginSessionService;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.member.controller.port.MemberAccountService;
import ur.here.member.domain.Member;
import ur.here.member.domain.dto.BasicsRequest;
import ur.here.member.domain.dto.MemberStatusResult;
import ur.here.member.domain.enums.Gender;
import ur.here.member.service.port.MemberRepository;

/**
 * 가입·탈퇴·회원 정보. 예전에는 앱이 DB 함수(register_verified_member, withdraw_member, cancel_withdrawal,
 * set_member_basics, set_display_name)를 직접 불렀다. 규칙은 같고 Member에 있다.
 */
@Service
@RequiredArgsConstructor
public class MemberAccountServiceImpl implements MemberAccountService {

    private final MemberRepository memberRepository;
    private final LoginSessionService loginSessionService;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public MemberStatusResult findStatus(UUID userId) {
        Instant now = clock.instant();
        Optional<Member> optionalMember = memberRepository.findByUserId(userId);
        return optionalMember
                .map(member -> MemberStatusResult.of(member, now))
                .orElseGet(MemberStatusResult::notRegistered);
    }

    @Override
    @Transactional
    public boolean register(UUID userId) {
        Instant now = clock.instant();
        if (memberRepository.findByUserId(userId).isPresent()) {
            return true;
        }
        if (!memberRepository.existsSocialAccount(userId, now)) {
            return false;
        }
        // 두 탭에서 동시에 가입해도 한 번만 들어간다
        memberRepository.saveIfAbsent(userId, now);
        return true;
    }

    /** 모든 기기를 로그아웃한다. 이미 발급한 access token은 MemberGateFilter가 막는다 */
    @Override
    @Transactional
    public void withdraw(UUID userId) {
        Member member = findMemberWithLock(userId);
        member.withdraw(clock.instant());
        loginSessionService.logoutAllDevices(userId);
    }

    @Override
    @Transactional
    public void cancelWithdrawal(UUID userId) {
        Member member = findMemberWithLock(userId);
        member.cancelWithdrawal(clock.instant());
    }

    @Override
    @Transactional
    public void saveBasics(UUID userId, BasicsRequest basicsRequest) {
        Member member = findMemberWithLock(userId);
        Gender gender = basicsRequest.getGender();
        LocalDate birthDate = basicsRequest.getBirthDate();
        Instant now = clock.instant();
        member.enterBasics(gender, birthDate, now);
    }

    @Override
    @Transactional
    public void changeDisplayName(UUID userId, String displayName) {
        Member member = findMemberWithLock(userId);
        member.changeDisplayName(displayName);
    }

    /** 회원 행은 한 번에 모든 열을 저장하므로, 탈퇴와 정보 변경이 겹쳐 서로 덮어쓰지 않게 잠근다 */
    private Member findMemberWithLock(UUID userId) {
        return memberRepository.findWithLockByUserId(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_MEMBER));
    }
}
