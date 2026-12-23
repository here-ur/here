package ur.here.report.controller.port;

import java.util.UUID;
import ur.here.report.domain.dto.ActivityRequest;
import ur.here.report.domain.dto.ActivityResult;

/**
 * 활동 기록(하루 숫자, 선택, 연습) 저장과 조회.
 */
public interface ActivitySyncService {

    /** 받은 기록을 저장된 기록과 합친다. 그 사이 동의를 철회했으면 저장하지 않고 거절한다 */
    void save(UUID userId, ActivityRequest activityRequest);

    /** 보관 기간 안의 기록 전부 */
    ActivityResult findActivity(UUID userId);
}
