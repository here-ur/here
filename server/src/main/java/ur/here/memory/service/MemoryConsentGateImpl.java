package ur.here.memory.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.controller.port.MemoryConsentGate;
import ur.here.memory.controller.port.MemoryConsentService;

/**
 * 서버 설정(기억 기능 켜짐)과 회원의 동의 기록으로 확인한다.
 */
@Component
@RequiredArgsConstructor
public class MemoryConsentGateImpl implements MemoryConsentGate {

    private final MemoryConsentService memoryConsentService;
    private final MemoryProperties memoryProperties;

    @Override
    public boolean isMemoryEnabled() {
        return memoryProperties.isEnabled();
    }

    @Override
    public void requireMemoryOpen() {
        if (!memoryProperties.isEnabled()) {
            throw new BusinessException(ErrorCode.MEMORY_NOT_OPEN);
        }
    }

    @Override
    public void requireConsent(UUID userId) {
        if (!memoryProperties.isEnabled()) {
            return;
        }
        if (!hasConsent(userId)) {
            throw new BusinessException(ErrorCode.MEMORY_CONSENT_REQUIRED);
        }
    }

    @Override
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
