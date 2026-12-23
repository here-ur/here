package ur.here.member.domain.dto;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.member.domain.ProfileName;
import ur.here.member.domain.enums.OnboardingQuestion;
import ur.here.member.domain.enums.TalkStyle;

/**
 * 캐릭터 만나기에서 회원이 정한 것. 지시문에 넣을 수 있게 걸러 둔 값이다.
 * 이름과 답이 로그에 찍히지 않게 toString을 만들지 않는다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class CompanionProfile {

    private final String companionName;
    /** 회원의 이름. 정하지 않았으면 빈 글자 */
    private final String nickname;
    private final Optional<TalkStyle> talkStyle;
    /** 답한 질문만, 질문 순서대로 */
    private final Map<OnboardingQuestion, String> answers;

    public static CompanionProfile of(String companionName, String nickname, String talkStyleCode,
            Map<OnboardingQuestion, String> answers) {
        String cleanCompanionName = ProfileName.cleanCompanion(companionName);
        String cleanNickname = ProfileName.cleanNickname(nickname);
        Map<OnboardingQuestion, String> orderedAnswers = new EnumMap<>(OnboardingQuestion.class);
        orderedAnswers.putAll(answers);
        return new CompanionProfile(cleanCompanionName, cleanNickname, TalkStyle.find(talkStyleCode),
                Collections.unmodifiableMap(orderedAnswers));
    }

    /** 저장한 프로필이 없는 회원 */
    public static CompanionProfile empty() {
        return of(null, null, null, Map.of());
    }
}
