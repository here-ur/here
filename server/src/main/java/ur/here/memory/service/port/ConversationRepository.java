package ur.here.memory.service.port;

import java.time.Instant;

/**
 * 대화 원문 저장소 포트.
 */
public interface ConversationRepository {

    /** cutoff 이전(포함)에 만든 대화 원문을 지운다. 지운 수를 돌려준다 */
    int deleteMessagesCreatedAtOrBefore(Instant cutoff);

    /** 원문이 하나도 남지 않은 대화 묶음을 지운다. 지운 수를 돌려준다 */
    int deleteEmptyBatches();
}
