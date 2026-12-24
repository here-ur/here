package ur.here.member.domain.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Locale;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.member.domain.enums.OnboardingQuestion;

/** 앱이 보낸 프로필. 쓸 수 있는 값인지는 MemberProfile이 정한다. 이름이 로그에 찍히지 않게 toString을 만들지 않는다 */
@Getter
@NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
public class ProfileRequest {

    @JsonProperty("companion")
    private String companionName;
    private String nickname;
    private String shape;
    private String color;
    private String voice;
    @JsonProperty("style")
    private String talkStyle;
    private String accessory;
    @JsonProperty("concern")
    private String concernCode;
    @JsonProperty("support")
    private String supportCode;
    /** 질문(lately, concern, want, support)별 답 */
    private Map<String, String> onboardingAnswers;

    /** 답하지 않은 질문이면 null */
    public String findAnswer(OnboardingQuestion question) {
        if (onboardingAnswers == null) {
            return null;
        }
        String key = question.name().toLowerCase(Locale.ROOT);
        return onboardingAnswers.get(key);
    }
}
