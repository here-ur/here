package ur.here.memory.domain.enums;

/**
 * 암호화한 요약이 저장되는 표. 표 이름이 암호화 aad에 들어가서, 한 표의 요약을 다른 표로 옮기면 풀리지 않는다.
 */
public enum SummaryTable {
    /** 기억 한 건의 요약 */
    CONVERSATION_MEMORIES("conversation_memories"),
    /** 회원별 누적 대화 요약 */
    CHAT_CONTEXT_STATE("chat_context_state");

    private final String tableName;

    SummaryTable(String tableName) {
        this.tableName = tableName;
    }

    public String tableName() {
        return tableName;
    }
}
