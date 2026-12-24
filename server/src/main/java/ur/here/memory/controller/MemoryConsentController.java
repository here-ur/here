package ur.here.memory.controller;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.request.JsonBodyReader;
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
    private final JsonBodyReader jsonBodyReader;

    /** 기억 동의를 받아야 하는지. 앱에 들어올 때 확인한다 */
    @GetMapping("/memory-consent")
    public ResponseEntity<ConsentStatusResponse> getConsentStatus(AuthenticatedMember member) {
        try {
            ConsentStatusResult consentStatus = memoryConsentService.findConsentStatus(member.getUserId());
            ConsentStatusResponse response = ConsentStatusResponse.from(consentStatus);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.CONSENT_STATUS_UNAVAILABLE);
        }
    }

    /** 필수 두 항목에 동의한다 */
    @PostMapping("/memory-consent")
    public ResponseEntity<ConsentSavedResponse> acceptConsent(AuthenticatedMember member, HttpServletRequest request) {
        memoryConsentGate.requireMemoryOpen();
        JsonNode body = jsonBodyReader.readSmall(request);
        ConsentRequest consentRequest = toConsentRequest(body);
        try {
            memoryConsentService.acceptConsent(member.getUserId(), consentRequest);
            ConsentSavedResponse response = ConsentSavedResponse.create();
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.CONSENT_SAVE_FAILED);
        }
    }

    /** 동의를 철회한다. 저장해 둔 기억과 대화도 함께 지운다 */
    @DeleteMapping("/memory-consent")
    public ResponseEntity<Void> withdrawConsent(AuthenticatedMember member) {
        memoryConsentGate.requireMemoryOpen();
        try {
            memoryConsentService.withdrawConsent(member.getUserId());
            return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.MEMORY_CHANGE_FAILED);
        }
    }

    private static ConsentRequest toConsentRequest(JsonNode body) {
        JsonNode version = body.path("version");
        String versionText = version.isString() ? version.asString() : null;
        boolean privacyAccepted = isTrue(body.path("privacy"));
        boolean sensitiveAccepted = isTrue(body.path("sensitive"));
        return ConsentRequest.of(body.has("version"), versionText, privacyAccepted, sensitiveAccepted);
    }

    /** "true" 같은 글자는 동의로 치지 않는다 */
    private static boolean isTrue(JsonNode value) {
        return value.isBoolean() && value.asBoolean();
    }
}
