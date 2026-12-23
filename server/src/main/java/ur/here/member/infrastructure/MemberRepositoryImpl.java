package ur.here.member.infrastructure;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.member.domain.Member;
import ur.here.member.domain.dto.CompanionProfile;
import ur.here.member.domain.enums.OnboardingQuestion;
import ur.here.member.infrastructure.jpa.MemberJpaRepository;
import ur.here.member.infrastructure.jpa.ProfileRow;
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

    @Override
    public List<String> findProfileNames(UUID userId) {
        return memberJpaRepository.findProfileNames(userId);
    }

    @Override
    public CompanionProfile findCompanionProfile(UUID userId) {
        return memberJpaRepository.findProfile(userId)
                .map(MemberRepositoryImpl::toCompanionProfile)
                .orElseGet(CompanionProfile::empty);
    }

    private static CompanionProfile toCompanionProfile(ProfileRow row) {
        Map<OnboardingQuestion, String> answers = new EnumMap<>(OnboardingQuestion.class);
        putAnswer(answers, OnboardingQuestion.LATELY, row.getLately(), null);
        putAnswer(answers, OnboardingQuestion.CONCERN, row.getConcern(), row.getConcernCode());
        putAnswer(answers, OnboardingQuestion.WANT, row.getWant(), null);
        putAnswer(answers, OnboardingQuestion.SUPPORT, row.getSupport(), row.getSupportCode());
        return CompanionProfile.of(row.getCompanion(), row.getNickname(), row.getStyle(), answers);
    }

    private static void putAnswer(Map<OnboardingQuestion, String> answers, OnboardingQuestion question,
            String savedAnswer, String oldCode) {
        Optional<String> answer = question.findAnswer(savedAnswer, oldCode);
        answer.ifPresent(text -> answers.put(question, text));
    }
}
