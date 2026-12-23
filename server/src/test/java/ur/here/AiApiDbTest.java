package ur.here;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import ur.here.common.ai.FakeAiServer;

/**
 * AI를 부르는 API 테스트의 공통 준비: 기억 기능이 켜져 있고, AI 대신 가짜 서버가 답한다. 회원은 동의를 마쳤다.
 */
abstract class AiApiDbTest extends MemoryApiDbTest {

    protected static final FakeAiServer AI = FakeAiServer.start();

    @DynamicPropertySource
    static void aiProperties(DynamicPropertyRegistry registry) {
        registry.add("here.ai.api-key", () -> "test-key");
        registry.add("here.ai.base-url", AI::baseUrl);
    }

    @BeforeEach
    void prepare() {
        AI.clear();
        insertConsent(userId, CONSENT_VERSION);
    }

    protected void withdrawConsent() {
        ADMIN.sql("update public.privacy_consents set revoked_at = now() where user_id = :u").param("u", userId).update();
    }
}
