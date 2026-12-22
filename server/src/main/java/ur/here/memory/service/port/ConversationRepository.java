package ur.here.memory.service.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ur.here.memory.domain.ConversationMessage;
import ur.here.memory.domain.HistoryCursor;

/**
 * 대화 원문 저장소 포트.
 */
public interface ConversationRepository {

    /** cutoff 이전(포함)에 만든 대화 원문을 지운다. 지운 수를 돌려준다 */
    int deleteMessagesCreatedAtOrBefore(Instant cutoff);

    /** 원문이 하나도 남지 않은 대화 묶음을 지운다. 지운 수를 돌려준다 */
    int deleteEmptyBatches();

    /** 회원의 원문(keptAfter 이후)을 최근 것부터 limit개 */
    List<ConversationMessage> findLatestMessages(UUID userId, Instant keptAfter, int limit);

    /** 회원의 원문(keptAfter 이후) 중 cursor보다 앞선 것을 최근 것부터 limit개 */
    List<ConversationMessage> findLatestMessagesBefore(UUID userId, HistoryCursor cursor, Instant keptAfter, int limit);

    /** 묶음의 원문 중 keptAfter 이후(초과)에 만든 것을 말한 순서대로 */
    List<ConversationMessage> findBatchMessages(UUID userId, UUID batchId, Instant keptAfter);

    /** 묶음 바로 앞의 다른 묶음 원문 limit개(keptAfter 이후), 말한 순서대로 */
    List<ConversationMessage> findMessagesBefore(UUID userId, UUID batchId, Instant keptAfter, int limit);
}
