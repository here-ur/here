package ur.here.home.controller;

import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ur.here.common.quota.RequestKind;
import ur.here.common.quota.RequestQuota;
import ur.here.common.security.AuthenticatedMember;
import ur.here.home.controller.port.HomeGreetingService;
import ur.here.home.controller.response.HomeGreetingResponse;
import ur.here.memory.controller.port.MemoryConsentGate;

/**
 * 홈 인사말 API.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api")
public class HomeGreetingController {

    private final HomeGreetingService homeGreetingService;
    private final MemoryConsentGate memoryConsentGate;
    private final RequestQuota requestQuota;

    /** 내 기억에서 고른 소재로 건네는 인사말 */
    @GetMapping("/home-greeting")
    public ResponseEntity<HomeGreetingResponse> getGreeting(AuthenticatedMember member) {
        UUID userId = member.getUserId();
        if (!memoryConsentGate.isMemoryEnabled()) {
            return respond(Optional.empty());
        }
        memoryConsentGate.requireConsent(userId);
        requestQuota.use(userId, RequestKind.HOME_GREETING);
        Optional<String> headline = homeGreetingService.findHeadline(userId);
        return respond(headline);
    }

    private static ResponseEntity<HomeGreetingResponse> respond(Optional<String> headline) {
        HomeGreetingResponse response = HomeGreetingResponse.of(headline);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }
}
