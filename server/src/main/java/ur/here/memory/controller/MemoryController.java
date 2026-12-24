package ur.here.memory.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.security.AuthenticatedMember;
import ur.here.memory.controller.port.MemoryConsentGate;
import ur.here.memory.controller.port.MemoryService;
import ur.here.memory.controller.response.MemoryListResponse;
import ur.here.memory.domain.dto.MemoryListResult;

/**
 * 내 기억 보기와 지우기 API.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api")
public class MemoryController {

    private final MemoryService memoryService;
    private final MemoryConsentGate memoryConsentGate;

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

    /** 기억 하나 지우기 */
    @DeleteMapping("/memories/{memoryId}")
    public ResponseEntity<Void> forgetMemory(AuthenticatedMember member, @PathVariable UUID memoryId) {
        memoryConsentGate.requireMemoryOpen();
        try {
            memoryService.forgetMemory(member.getUserId(), memoryId);
            return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.MEMORY_CHANGE_FAILED);
        }
    }
}
