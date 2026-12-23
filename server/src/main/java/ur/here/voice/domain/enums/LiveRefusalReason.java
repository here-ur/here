package ur.here.voice.domain.enums;

/** OpenAI가 음성 통화를 거절한 이유 */
public enum LiveRefusalReason {
    /** 우리 계정의 결제·사용 한도 */
    QUOTA,
    /** 동시에 연결된 통화가 많음 */
    CONCURRENCY,
    /** 짧은 시간에 요청이 많음 */
    RATE_LIMIT,
    OTHER
}
