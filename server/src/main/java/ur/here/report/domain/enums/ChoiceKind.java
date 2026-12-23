package ur.here.report.domain.enums;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 날짜마다 하나씩 남기는 활동 선택의 종류와 고를 수 있는 글자 값.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public enum ChoiceKind {

    /** 그날 심은 이야기 씨앗 */
    SEED("seed", false, Set.of("tasty", "laugh", "weekend", "song", "walk", "friend", "work-small", "place", "morning",
            "pet", "rest-best", "thanks")),
    /** 내가 고른 표정(비움은 되돌리기) */
    MINE("mine", true, Set.of("sunny", "cozy", "cloudy", "rain", "thunder", "wind")),
    /** AI가 고른 표정(none은 고르지 못함) */
    AI("ai", true, Set.of("sunny", "cozy", "cloudy", "rain", "thunder", "wind", "none")),
    /** AI에게 표정을 물어본 시각. 글자가 아니라 숫자(ms) */
    TRIED("tried", false, Set.of()),
    /** 표정 고르기 허락 설정. 날짜와 상관없이 한 줄만 둔다 */
    SKY("sky", false, Set.of("on", "off"));

    /** DB와 JSON에 쓰는 이름 */
    private final String code;
    private final boolean emptyAllowed;
    private final Set<String> allowedTexts;

    public static Optional<ChoiceKind> find(String code) {
        return Arrays.stream(values())
                .filter(choiceKind -> choiceKind.code.equals(code))
                .findFirst();
    }
}
