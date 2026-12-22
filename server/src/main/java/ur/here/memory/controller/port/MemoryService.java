package ur.here.memory.controller.port;

import java.util.UUID;
import ur.here.memory.domain.dto.ConsentStatusResult;
import ur.here.memory.domain.dto.MemoryListResult;

/**
 * 회원이 보는 기억: 동의 상태와 기억 목록. 지금은 조회만 있다.
 */
public interface MemoryService {

    /** 기억 동의를 받아야 하는지 */
    ConsentStatusResult findConsentStatus(UUID userId);

    /** 내 기억 목록(최근 것부터 100개, 지운 것 제외) */
    MemoryListResult findMemories(UUID userId);
}
