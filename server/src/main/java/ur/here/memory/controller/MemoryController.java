package ur.here.memory.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.security.AuthenticatedMember;
import ur.here.memory.controller.port.MemoryService;
import ur.here.memory.controller.response.ConsentStatusResponse;
import ur.here.memory.controller.response.MemoryListResponse;
import ur.here.memory.domain.dto.ConsentStatusResult;
import ur.here.memory.domain.dto.MemoryListResult;

/**
 * 기억 동의 상태와 기억 목록 조회 API.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api")
public class MemoryController {

    private final MemoryService memoryService;

    /** 기억 동의를 받아야 하는지. 앱에 들어올 때 확인한다 */
    @GetMapping("/memory-consent")
    public ResponseEntity<ConsentStatusResponse> getConsentStatus(AuthenticatedMember member) {
        try {
            ConsentStatusResult consentStatus = memoryService.findConsentStatus(member.getUserId());
            ConsentStatusResponse response = ConsentStatusResponse.from(consentStatus);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.CONSENT_STATUS_UNAVAILABLE);
        }
    }

    /** 내 기억 목록 */
    @GetMapping("/memories")
    public ResponseEntity<MemoryListResponse> getMemories(AuthenticatedMember member) {
        try {
            MemoryListResult memoryList = memoryService.findMemories(member.getUserId());
            MemoryListResponse response = MemoryListResponse.from(memoryList);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.MEMORIES_UNAVAILABLE);
        }
    }
}
