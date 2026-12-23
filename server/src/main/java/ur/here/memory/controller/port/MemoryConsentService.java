package ur.here.memory.controller.port;

import java.util.UUID;
import ur.here.memory.domain.dto.ConsentRequest;
import ur.here.memory.domain.dto.ConsentStatusResult;

/**
 * 개인정보 이용 동의(기억 동의)와 철회.
 */
public interface MemoryConsentService {

    /** 기억 동의를 받아야 하는지 */
    ConsentStatusResult findConsentStatus(UUID userId);

    /** 기억을 포함한 버전에 동의한 회원인지 */
    boolean hasMemoryConsent(UUID userId);

    /** 대화 저장을 포함한 버전에 동의한 회원인지 */
    boolean hasConversationConsent(UUID userId);

    /** 지금 버전에 동의한다. 화면이 예전 버전이거나 필수 항목이 빠졌으면 거절한다 */
    void acceptConsent(UUID userId, ConsentRequest consentRequest);

    /** 동의를 철회하고 저장해 둔 기억·대화·대화 요약·배운 선호·활동 기록을 지운다 */
    void withdrawConsent(UUID userId);
}
