package ur.here.memory.controller.port;

import java.util.List;
import java.util.UUID;
import ur.here.memory.domain.dto.MemoryListResult;
import ur.here.memory.domain.dto.MemoryResult;

/**
 * 회원의 기억: 목록, 관련 있는 기억 찾기, 지우기.
 */
public interface MemoryService {

    /** 내 기억 목록(최근 것부터 100개, 지운 것 제외) */
    MemoryListResult findMemories(UUID userId);

    /** 지금 하는 말(검색용 숫자로 바꾼 것)과 관련 있는 내 기억을 가까운 것부터 찾는다. 글·음성 대화의 답에 쓴다 */
    List<MemoryResult> findRelatedMemories(UUID userId, float[] embedding);

    /** 완료된 내 기억을 최근에 만든 것부터 limit개. 동의는 부르는 쪽이 먼저 확인한다. 홈 인사에 쓴다 */
    List<MemoryResult> findLatestReadyMemories(UUID userId, int limit);

    /** 내 기억을 지운다. 내 기억이 아니면 지우지 않고 없는 기억으로 답한다 */
    void forgetMemory(UUID userId, UUID memoryId);
}
