package ur.here.memory.controller.port;

import java.util.UUID;
import ur.here.memory.domain.dto.HistoryPageResult;

/**
 * 계정에 저장된 대화: 이전 대화 보기, 보관 기간 정리.
 */
public interface ConversationService {

    /**
     * 내 이전 대화 한 쪽(최근 것부터 30개씩, 쪽 안에서는 말한 순서).
     * before·id는 앞 쪽에서 받은 위치를 그대로 받는다. 둘 다 없으면 가장 최근 쪽.
     */
    HistoryPageResult findHistory(UUID userId, String before, String id);

    /** 보관 기간(30일)이 끝난 대화 원문과 빈 대화 묶음을 지운다. 지운 원문 수를 돌려준다 */
    int deleteExpiredMessages();
}
