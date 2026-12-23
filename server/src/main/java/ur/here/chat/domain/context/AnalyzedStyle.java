package ur.here.chat.domain.context;

import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 대화 분석 AI가 고른 이번 말의 분위기. 그대로 쓰지 않고 TurnStyle로 다시 정한다.
 */
@Getter
@RequiredArgsConstructor
public enum AnalyzedStyle {

    PLAIN("plain"),
    /** 상황에서 저절로 나오는 농담 */
    SITUATIONAL_WIT("situational_wit"),
    /** 장난스러운 도발 */
    PLAYFUL_CHALLENGE("playful_challenge"),
    /** 농담을 해 달라는 요청 */
    JOKE_REQUEST("joke_request"),
    SERIOUS("serious");

    private final String code;

    public static Optional<AnalyzedStyle> find(String code) {
        for (AnalyzedStyle analyzedStyle : values()) {
            if (analyzedStyle.code.equals(code)) {
                return Optional.of(analyzedStyle);
            }
        }
        return Optional.empty();
    }

    /** 농담으로 받아도 되는 분위기인지 */
    public boolean isPlayful() {
        return this == SITUATIONAL_WIT || this == PLAYFUL_CHALLENGE || this == JOKE_REQUEST;
    }
}
