package ur.here.member.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.member.domain.dto.ProfileRequest;
import ur.here.member.domain.enums.OnboardingQuestion;
import ur.here.member.domain.enums.TalkStyle;

/**
 * 캐릭터 만나기와 꾸미기에서 회원이 정한 것(member_profiles). 회원당 하나다.
 * 행이 없으면 한 번도 저장하지 않은 것이고, 캐릭터 이름이 비어 있으면 처음부터 다시 만들려고 지운 것이다.
 */
@Entity
@Table(name = "member_profiles")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class MemberProfile {

    private static final int MAX_NICKNAME_CHARS = 20;
    private static final Pattern CONTROL_LETTER = Pattern.compile("\\p{Cntrl}");
    // 모양·색 같은 선택지의 값. 목록은 앱(src/lib/onboarding.ts)에 있고 자주 늘어나서 형식만 본다
    private static final Pattern OPTION_CODE = Pattern.compile("[a-z_-]{1,40}");

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "companion_name")
    private String companionName;

    /** 회원이 불러 달라고 한 이름. 정하지 않았으면 빈 글자 */
    private String nickname = "";

    private String shape;

    private String color;

    private String voice;

    @Column(name = "talk_style")
    private String talkStyle;

    private String accessory;

    /** 질문 2·4의 답을 줄인 값. 답을 글로 남기기 전의 계정은 이것만 있다 */
    @Column(name = "concern_code")
    private String concernCode;

    @Column(name = "support_code")
    private String supportCode;

    @Column(name = "lately_answer")
    private String latelyAnswer;

    @Column(name = "concern_answer")
    private String concernAnswer;

    @Column(name = "want_answer")
    private String wantAnswer;

    @Column(name = "support_answer")
    private String supportAnswer;

    @Column(name = "updated_at")
    private Instant updatedAt;

    private MemberProfile(UUID userId) {
        this.userId = Objects.requireNonNull(userId, "userId");
    }

    public static MemberProfile emptyOf(UUID userId) {
        return new MemberProfile(userId);
    }

    /** 처음부터 다시 만들려고 지운 상태인지 */
    public boolean isReset() {
        return companionName == null;
    }

    /** 앱이 보낸 프로필로 모두 바꾼다. 모르는 값은 남기지 않는다 */
    public void change(ProfileRequest request, Instant now) {
        String requestedName = request.getCompanionName();
        if (requestedName == null || requestedName.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_PROFILE);
        }
        this.companionName = ProfileName.cleanCompanion(requestedName);
        this.nickname = cleanNickname(request.getNickname());
        this.shape = optionCodeOrNull(request.getShape());
        this.color = optionCodeOrNull(request.getColor());
        this.voice = optionCodeOrNull(request.getVoice());
        this.talkStyle = TalkStyle.find(request.getTalkStyle()).map(TalkStyle::getCode).orElse(null);
        this.accessory = optionCodeOrNull(request.getAccessory());
        this.concernCode = optionCodeOrNull(request.getConcernCode());
        this.supportCode = optionCodeOrNull(request.getSupportCode());
        this.latelyAnswer = answerOrNull(request, OnboardingQuestion.LATELY);
        this.concernAnswer = answerOrNull(request, OnboardingQuestion.CONCERN);
        this.wantAnswer = answerOrNull(request, OnboardingQuestion.WANT);
        this.supportAnswer = answerOrNull(request, OnboardingQuestion.SUPPORT);
        this.updatedAt = now;
    }

    /** 캐릭터 만나기를 처음부터 다시 하도록 모두 지운다 */
    public void reset(Instant now) {
        this.companionName = null;
        this.nickname = "";
        this.shape = null;
        this.color = null;
        this.voice = null;
        this.talkStyle = null;
        this.accessory = null;
        this.concernCode = null;
        this.supportCode = null;
        this.latelyAnswer = null;
        this.concernAnswer = null;
        this.wantAnswer = null;
        this.supportAnswer = null;
        this.updatedAt = now;
    }

    /** 답한 질문만. 답이 글로 없는 예전 계정은 줄인 값으로 찾는다 */
    public Map<OnboardingQuestion, String> findAnswers() {
        Map<OnboardingQuestion, String> answers = new EnumMap<>(OnboardingQuestion.class);
        putAnswer(answers, OnboardingQuestion.LATELY, latelyAnswer, null);
        putAnswer(answers, OnboardingQuestion.CONCERN, concernAnswer, concernCode);
        putAnswer(answers, OnboardingQuestion.WANT, wantAnswer, null);
        putAnswer(answers, OnboardingQuestion.SUPPORT, supportAnswer, supportCode);
        return answers;
    }

    private static void putAnswer(Map<OnboardingQuestion, String> answers, OnboardingQuestion question,
            String savedAnswer, String oldCode) {
        Optional<String> answer = question.findAnswer(savedAnswer, oldCode);
        answer.ifPresent(text -> answers.put(question, text));
    }

    private static String cleanNickname(String name) {
        if (name == null) {
            return "";
        }
        String printable = CONTROL_LETTER.matcher(name).replaceAll("").strip();
        int letterCount = printable.codePointCount(0, printable.length());
        int end = printable.offsetByCodePoints(0, Math.min(letterCount, MAX_NICKNAME_CHARS));
        return printable.substring(0, end);
    }

    private static String optionCodeOrNull(String code) {
        boolean valid = code != null && OPTION_CODE.matcher(code).matches();
        return valid ? code : null;
    }

    private static String answerOrNull(ProfileRequest request, OnboardingQuestion question) {
        String answer = request.findAnswer(question);
        return question.findAnswer(answer, null).orElse(null);
    }
}
