package ur.here.memory.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.security.AuthenticatedMember;
import ur.here.memory.controller.port.ConversationService;
import ur.here.memory.controller.response.HistoryResponse;
import ur.here.memory.domain.dto.HistoryPageResult;

/**
 * 계정에 저장된 대화 API. 지금은 이전 대화 보기만 있다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api")
public class ConversationController {

    private final ConversationService conversationService;

    /** 이전 대화 한 쪽. before·id는 앞 응답의 cursor 값 */
    @GetMapping("/conversations")
    public ResponseEntity<HistoryResponse> getHistory(AuthenticatedMember member,
            @RequestParam(required = false) String before, @RequestParam(required = false) String id) {
        try {
            HistoryPageResult historyPage = conversationService.findHistory(member.getUserId(), before, id);
            HistoryResponse response = HistoryResponse.from(historyPage);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.HISTORY_UNAVAILABLE);
        }
    }
}
