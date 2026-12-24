package ur.here.memory.controller;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.quota.RequestKind;
import ur.here.common.quota.RequestQuota;
import ur.here.common.security.AuthenticatedMember;
import ur.here.memory.controller.port.ConversationService;
import ur.here.memory.controller.request.ConversationSaveRequest;
import ur.here.memory.controller.response.HistoryResponse;
import ur.here.memory.controller.response.SavedResponse;
import ur.here.memory.domain.dto.ConversationBatchRequest;
import ur.here.memory.domain.dto.HistoryPageResult;
import ur.here.memory.service.ConversationSummaryQueue;
import ur.here.report.service.ActivitySyncWorker;

/**
 * 계정에 저장된 대화 API: 이전 대화 보기, 새 대화 저장. 대화가 바뀌었을 수 있으면 활동 숫자를 비동기로 다시 집계한다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api")
public class ConversationController {

    private final ConversationService conversationService;
    private final ActivitySyncWorker activitySyncWorker;
    private final ConversationSummaryQueue conversationSummaryQueue;
    private final RequestQuota requestQuota;
    private final Clock clock;

    /** 이전 대화 한 쪽. before·id는 앞 응답의 cursor 값 */
    @GetMapping("/conversations")
    public HistoryResponse getHistory(AuthenticatedMember member,
            @RequestParam(required = false) String before, @RequestParam(required = false) String id) {
        try {
            HistoryPageResult historyPage = conversationService.findHistory(member.getUserId(), before, id);
            activitySyncWorker.recountLater(member.getUserId());
            HistoryResponse response = HistoryResponse.from(historyPage);
            return response;
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.HISTORY_UNAVAILABLE);
        }
    }

    /** 새 대화 묶음 저장(멱등). 같은 묶음 ID로 재요청해도 한 번만 저장된다 */
    @PostMapping("/conversations")
    public SavedResponse saveConversation(AuthenticatedMember member,
            @RequestBody ConversationSaveRequest saveRequest) {
        UUID userId = member.getUserId();
        conversationService.requireAccess(userId);
        requestQuota.use(userId, RequestKind.VOICE_MEMORY);
        Instant now = clock.instant();
        ConversationBatchRequest batchRequest = saveRequest.toBatchRequest(now);
        try {
            conversationService.saveBatch(userId, batchRequest);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.CONVERSATION_SAVE_FAILED);
        }
        activitySyncWorker.recountLater(userId);
        conversationSummaryQueue.add(userId, batchRequest.getId());
        SavedResponse response = SavedResponse.create();
        return response;
    }
}
