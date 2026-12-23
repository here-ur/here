package ur.here.common.ai;

/**
 * AI가 답하기 전에 얼마나 생각할지. 대화 중 실시간 분석은 NONE(빨리), 백그라운드 요약과 음성 답은 LOW, 글 답은 MEDIUM.
 */
public enum ReasoningEffort {
    NONE, LOW, MEDIUM;

    /** Runyour 요청에 쓰는 값(소문자) */
    public String apiValue() {
        return name().toLowerCase();
    }
}
