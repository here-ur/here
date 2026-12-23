package ur.here.chat.domain.context;

/**
 * 이번 답변의 분위기. 정하지 않은 답변이 대부분이다.
 */
public enum TurnStyle {
    /** 농담으로 받아친다 */
    WIT,
    /** 먼저 떠오른 한마디를 한다 */
    SITUATIONAL_WIT,
    /** 힘든 기색이 있어 차분하게 받는다 */
    SERIOUS,
    /** 방금 농담했으니 평범하게 받는다 */
    PLAIN
}
