package ur.here.member.controller.response;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.member.domain.MemberProfile;
import ur.here.member.domain.enums.OnboardingQuestion;

/**
 * 저장한 프로필. saved가 false면 한 번도 저장하지 않은 것이고, saved인데 profile이 null이면 처음부터 다시 만들려고 지운 것이다.
 * 앱은 이 둘을 구분해, 지운 캐릭터를 기기에 남은 옛 설정으로 되살리지 않는다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ProfileResponse {

    private final boolean saved;
    private final Profile profile;

    public static ProfileResponse of(Optional<MemberProfile> optionalProfile) {
        Profile profile = optionalProfile
                .filter(memberProfile -> !memberProfile.isReset())
                .map(Profile::from)
                .orElse(null);
        return new ProfileResponse(optionalProfile.isPresent(), profile);
    }

    /** 키 이름은 앱의 Profile(src/lib/onboarding.ts)과 같다 */
    @Getter
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Profile {

        private final String companion;
        private final String nickname;
        private final String shape;
        private final String color;
        private final String voice;
        private final String style;
        private final String accessory;
        private final String concern;
        private final String support;
        private final Map<String, String> onboardingAnswers;

        private static Profile from(MemberProfile profile) {
            Map<String, String> answers = new LinkedHashMap<>();
            for (Map.Entry<OnboardingQuestion, String> answer : profile.findAnswers().entrySet()) {
                String question = answer.getKey().name().toLowerCase(Locale.ROOT);
                answers.put(question, answer.getValue());
            }
            return new Profile(profile.getCompanionName(), profile.getNickname(), profile.getShape(), profile.getColor(),
                    profile.getVoice(), profile.getTalkStyle(), profile.getAccessory(), profile.getConcernCode(),
                    profile.getSupportCode(), answers);
        }
    }
}
