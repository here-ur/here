package ur.here.memory.domain.enums;

import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 대화에서 배우는 선호의 항목. DB와 암호화 aad에는 code로 적는다(conversation_preferences.preference).
 */
@Getter
@RequiredArgsConstructor
public enum PreferenceKey {

    /** 고민을 말할 때 바라는 것: 듣기 또는 조언 */
    SUPPORT("support", true, false),
    /** 먼저 추천·제안해도 되는지 */
    SUGGESTIONS("suggestions", true, false),
    /** 말투 */
    SPEECH("speech", false, true),
    /** 이름·호칭으로 부르기 */
    ADDRESS("address", false, true),
    /** 농담 */
    HUMOR("humor", false, true);

    private final String code;
    /** 직접 말하지 않아도 답변 방식에 대한 반응으로 배우는 항목인지 */
    private final boolean learnedFromFeedback;
    /** 첫인사에서도 지키는 항목인지. 나머지는 지난 이야기를 꺼내는 셈이라 첫인사에 쓰지 않는다 */
    private final boolean usedInOpening;

    /** 저장된 글자로 항목을 찾는다. 모르는 글자면 비어 있다 */
    public static Optional<PreferenceKey> find(String code) {
        for (PreferenceKey preferenceKey : values()) {
            if (preferenceKey.code.equals(code)) {
                return Optional.of(preferenceKey);
            }
        }
        return Optional.empty();
    }
}
