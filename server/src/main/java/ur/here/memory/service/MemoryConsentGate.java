package ur.here.memory.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.controller.port.MemoryConsentService;

/**
 * 기억 기능이 열려 있는지, 동의한 회원인지 확인하는 문. 대화 내용을 다루는 API가 일을 시작하기 전에 부른다.
 */
@Component
@RequiredArgsConstructor
public class MemoryConsentGate {

    private final MemoryConsentService memoryConsentService;
    private final MemoryProperties memoryProperties;

    public boolean isMemoryEnabled() {
        return memoryProperties.isEnabled();
    }

    /** 기억 기능이 꺼진 서버면 막는다 */
    public void requireMemoryOpen() {
        if (!memoryProperties.isEnabled()) {
            throw new BusinessException(ErrorCode.MEMORY_NOT_OPEN);
        }
    }

    /** 동의하지 않은 회원을 막는다. 기억 기능이 꺼진 서버에는 동의 절차가 없으므로 통과시킨다 */
    public void requireConsent(UUID userId) {
        if (!memoryProperties.isEnabled()) {
            return;
        }
        if (!hasConsent(userId)) {
            throw new BusinessException(ErrorCode.MEMORY_CONSENT_REQUIRED);
        }
    }

    /** 대화 저장에 동의한 회원인지. 확인하지 못하면 503으로 막는다 */
    public boolean hasConversationConsent(UUID userId) {
        try {
            return memoryConsentService.hasConversationConsent(userId);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.CONVERSATION_SETTING_UNAVAILABLE);
        }
    }

    private boolean hasConsent(UUID userId) {
        try {
            return memoryConsentService.hasMemoryConsent(userId);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.CONSENT_STATUS_UNAVAILABLE);
        }
    }
}
