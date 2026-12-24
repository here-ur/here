package ur.here.memory.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.security.AuthenticatedMember;
import ur.here.memory.controller.port.MemoryConsentGate;
import ur.here.memory.controller.port.MemoryConsentService;
import ur.here.memory.controller.response.ConsentSavedResponse;
import ur.here.memory.controller.response.ConsentStatusResponse;
import ur.here.memory.domain.dto.ConsentRequest;
import ur.here.memory.domain.dto.ConsentStatusResult;

/**
 * 기억 동의 API: 받아야 하는지 확인, 동의, 철회.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api")
public class MemoryConsentController {

    private final MemoryConsentService memoryConsentService;
    private final MemoryConsentGate memoryConsentGate;

    /** 기억 동의를 받아야 하는지. 앱에 들어올 때 확인한다 */
    @GetMapping("/memory-consent")
    public ConsentStatusResponse getConsentStatus(AuthenticatedMember member) {
        try {
            ConsentStatusResult consentStatus = memoryConsentService.findConsentStatus(member.getUserId());
            ConsentStatusResponse response = ConsentStatusResponse.from(consentStatus);
            return response;
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.CONSENT_STATUS_UNAVAILABLE);
        }
    }

    /** 필수 두 항목에 동의한다 */
    @PostMapping("/memory-consent")
    public ConsentSavedResponse acceptConsent(AuthenticatedMember member,
            @RequestBody ConsentRequest consentRequest) {
        memoryConsentGate.requireMemoryOpen();
        try {
            memoryConsentService.acceptConsent(member.getUserId(), consentRequest);
            ConsentSavedResponse response = ConsentSavedResponse.create();
            return response;
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.CONSENT_SAVE_FAILED);
        }
    }

    /** 동의를 철회한다. 저장해 둔 기억과 대화도 함께 지운다 */
    @DeleteMapping("/memory-consent")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdrawConsent(AuthenticatedMember member) {
        memoryConsentGate.requireMemoryOpen();
        try {
            memoryConsentService.withdrawConsent(member.getUserId());
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.MEMORY_CHANGE_FAILED);
        }
    }
}
