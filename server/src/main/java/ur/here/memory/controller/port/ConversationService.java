package ur.here.memory.controller.port;

import java.util.List;
import java.util.UUID;
import ur.here.memory.domain.dto.ConversationBatchRequest;
import ur.here.memory.domain.dto.HistoryMessageResult;
import ur.here.memory.domain.dto.HistoryPageResult;
import ur.here.memory.domain.dto.KeptMessageStats;

/**
 * 계정에 저장된 대화: 이전 대화 보기, 보관 기간 정리.
 */
public interface ConversationService {

    /** 최근 원문 limit개, 말한 순서대로. 회원이 지운 기억의 원문은 뺀다. 동의는 부르는 쪽이 확인한다 */
    List<HistoryMessageResult> findRecentMessages(UUID userId, int limit);

    /** 대화를 저장하고 볼 수 있는 상태인지 확인한다. 기능 꺼짐 404, 동의 없음 403, 확인 실패·암호화 키 없음 503 */
    void requireAccess(UUID userId);

    /** 앱이 보낸 대화 묶음을 저장한다. 이미 저장한 묶음이나 원문을 다시 보내면 그대로 두고, 내용이 다르면 거절한다 */
    void saveBatch(UUID userId, ConversationBatchRequest batchRequest);

    /** 보관 중인 내 원문 전부(30일). 리포트 숫자를 셀 때 쓴다 */
    List<HistoryMessageResult> findKeptMessages(UUID userId);

    /** 보관 중인 내 원문의 개수와 마지막으로 받은 시각. 대화가 바뀌었는지 확인할 때 쓴다 */
    KeptMessageStats findKeptMessageStats(UUID userId);

    /**
     * 내 이전 대화 한 쪽(최근 것부터 30개씩, 쪽 안에서는 말한 순서).
     * before·id는 앞 쪽에서 받은 위치를 그대로 받는다. 둘 다 없으면 가장 최근 쪽.
     */
    HistoryPageResult findHistory(UUID userId, String before, String id);

    /** 보관 기간(30일)이 끝난 대화 원문과 빈 대화 묶음을 지운다. 지운 원문 수를 돌려준다 */
    int deleteExpiredMessages();
}
