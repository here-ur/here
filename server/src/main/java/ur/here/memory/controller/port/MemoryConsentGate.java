package ur.here.memory.controller.port;

import java.util.UUID;

/**
 * 기억 기능이 열려 있는지, 동의한 회원인지 확인하는 문. 대화 내용을 다루는 API가 일을 시작하기 전에 부른다.
 */
public interface MemoryConsentGate {

    boolean isMemoryEnabled();

    /** 기억 기능이 꺼진 서버면 막는다 */
    void requireMemoryOpen();

    /** 동의하지 않은 회원을 막는다. 기억 기능이 꺼진 서버에는 동의 절차가 없으므로 통과시킨다 */
    void requireConsent(UUID userId);

    /** 대화 저장에 동의한 회원인지. 확인하지 못하면 503으로 막는다 */
    boolean hasConversationConsent(UUID userId);
}
