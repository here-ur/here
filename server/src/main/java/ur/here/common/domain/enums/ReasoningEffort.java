package ur.here.common.domain.enums;

/**
 * AI가 답하기 전에 얼마나 생각할지. 대화 중 실시간 분석은 NONE(빨리), 백그라운드 요약은 LOW.
 */
public enum ReasoningEffort {
    NONE, LOW;

    /** Runyour 요청에 쓰는 값(소문자) */
    public String apiValue() {
        return name().toLowerCase();
    }
}
