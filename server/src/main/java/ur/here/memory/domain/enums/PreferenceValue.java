package ur.here.memory.domain.enums;

import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 선호 항목마다 정해진 값. 사용자가 한 말을 그대로 저장하지 않고 이 값 중 하나로만 남긴다.
 */
@Getter
@RequiredArgsConstructor
public enum PreferenceValue {

    LISTEN_FIRST(PreferenceKey.SUPPORT, "listen_first"),
    ADVICE_WELCOME(PreferenceKey.SUPPORT, "advice_welcome"),
    ON_REQUEST(PreferenceKey.SUGGESTIONS, "on_request"),
    WELCOME(PreferenceKey.SUGGESTIONS, "welcome"),
    POLITE(PreferenceKey.SPEECH, "polite"),
    CASUAL(PreferenceKey.SPEECH, "casual"),
    /** 이름이나 호칭으로 부르지 않기 */
    OMIT(PreferenceKey.ADDRESS, "omit"),
    OFF(PreferenceKey.HUMOR, "off"),
    /** 농담은 괜찮지만 놀리지 않기 */
    NO_TEASING(PreferenceKey.HUMOR, "no_teasing");

    private final PreferenceKey key;
    private final String code;

    /** 이 항목에 쓸 수 있는 값을 찾는다. 다른 항목의 값이나 모르는 값이면 비어 있다 */
    public static Optional<PreferenceValue> find(PreferenceKey key, String code) {
        for (PreferenceValue preferenceValue : values()) {
            if (preferenceValue.key == key && preferenceValue.code.equals(code)) {
                return Optional.of(preferenceValue);
            }
        }
        return Optional.empty();
    }
}
