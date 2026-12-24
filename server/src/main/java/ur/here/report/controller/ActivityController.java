package ur.here.report.controller;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.security.AuthenticatedMember;
import ur.here.memory.controller.port.MemoryConsentGate;
import ur.here.report.controller.request.ActivitySyncRequest;
import ur.here.report.controller.response.ActivityResponse;
import ur.here.report.domain.dto.ActivityRequest;
import ur.here.report.domain.dto.ActivityResult;
import ur.here.report.service.ActivitySyncWorker;

/**
 * 리포트·정원 활동 기록을 계정과 맞추는 API. 숫자와 고른 값만 오가고 대화 원문은 돌려주지 않는다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api")
public class ActivityController {

    private final ActivitySyncWorker activitySyncWorker;
    private final MemoryConsentGate memoryConsentGate;
    private final Clock clock;

    /** 계정에 저장된 활동 기록 */
    @GetMapping("/activity")
    public ActivityResponse getActivity(AuthenticatedMember member) {
        UUID userId = member.getUserId();
        requireAccess(userId);
        try {
            ActivityResult activityResult = activitySyncWorker.findRecounted(userId);
            return toResponse(activityResult);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.ACTIVITY_SYNC_FAILED);
        }
    }

    /** 기기에 있던 활동 기록을 계정 기록과 합치고 합친 결과를 돌려준다 */
    @PostMapping("/activity")
    public ActivityResponse syncActivity(AuthenticatedMember member,
            @RequestBody ActivitySyncRequest syncRequest) {
        UUID userId = member.getUserId();
        requireAccess(userId);
        Instant now = clock.instant();
        ActivityRequest activityRequest = syncRequest.toActivityRequest(now);
        try {
            ActivityResult activityResult = activitySyncWorker.sync(userId, activityRequest);
            return toResponse(activityResult);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.ACTIVITY_SYNC_FAILED);
        }
    }

    /** 기억 기능이 열려 있고 대화 저장에 동의한 회원만 통과시킨다 */
    private void requireAccess(UUID userId) {
        if (!memoryConsentGate.isMemoryEnabled()) {
            throw new BusinessException(ErrorCode.ACTIVITY_DISABLED);
        }
        if (!memoryConsentGate.hasConversationConsent(userId)) {
            throw new BusinessException(ErrorCode.ACTIVITY_CONSENT_REQUIRED);
        }
    }

    private static ActivityResponse toResponse(ActivityResult activityResult) {
        ActivityResponse response = ActivityResponse.from(activityResult);
        return response;
    }
}
