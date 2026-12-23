package ur.here.chat.domain.context;

import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 이번 말에 어떻게 이어 갈지 알려 주는 신호. 이번 답변에만 쓰고 저장하지 않는다.
 */
@Getter
@RequiredArgsConstructor
public enum TurnCue {

    INVITE("invite"),
    /** 화제를 바꿀 때 */
    PIVOT("pivot"),
    ENGAGED("engaged"),
    /** 잠깐 기다려 달라는 말 */
    HOLDING("holding"),
    /** 대화를 마치는 말 */
    CLOSE("close"),
    /** 동의를 재촉하는 말 */
    PRESS_AGREE("press_agree"),
    /** 우리가 꺼낸 화제를 거절하는 말 */
    DECLINE("decline"),
    /** 겪은 일을 이야기하는 중 */
    STORY("story"),
    /** 생각을 보태도 좋은 때 */
    PERSPECTIVE("perspective"),
    /** 듣기만 원할 때 */
    LISTEN("listen");

    /** AI의 답과 지시문에 적는 글자 */
    private final String code;

    /** "none"이거나 모르는 글자면 비어 있다 */
    public static Optional<TurnCue> find(String code) {
        for (TurnCue turnCue : values()) {
            if (turnCue.code.equals(code)) {
                return Optional.of(turnCue);
            }
        }
        return Optional.empty();
    }
}
