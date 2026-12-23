package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * 기억 기능은 켰지만 대화 암호화 키가 없는 서버의 기억·대화 기록 조회 API.
 */
@TestPropertySource(properties = "here.memory.enabled=true")
class MemoryWithoutKeysApiTest extends ApiDbTest {

    private static final String PROTECTION_UNAVAILABLE =
            "{\"error\":\"대화 보호 설정을 확인하지 못했어요. 잠시 뒤 다시 시도해 주세요.\"}";

    @Test
    void 암호화_키가_없으면_기억을_보여_주지_않는다() {
        // given / when
        HttpResponse<String> response = get("/api/memories");

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertBody(response, PROTECTION_UNAVAILABLE);
    }

    @Test
    void 암호화_키가_없으면_이전_대화를_보여_주지_않는다() {
        // given
        ADMIN.sql("""
                insert into public.privacy_consents (user_id, version, privacy_accepted, sensitive_accepted)
                values (:u, :v, true, true)""")
                .param("u", userId).param("v", CONSENT_VERSION).update();

        // when
        HttpResponse<String> response = get("/api/conversations");

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertBody(response, PROTECTION_UNAVAILABLE);
    }

    @Test
    void 암호화_키가_없으면_대화를_저장하지_않는다() {
        // given
        ADMIN.sql("""
                insert into public.privacy_consents (user_id, version, privacy_accepted, sensitive_accepted)
                values (:u, :v, true, true)""")
                .param("u", userId).param("v", CONSENT_VERSION).update();

        // when
        HttpResponse<String> conversation = post("/api/conversations", "{}");

        // then
        assertThat(conversation.statusCode()).isEqualTo(503);
        assertBody(conversation, PROTECTION_UNAVAILABLE);
    }

    @Test
    void 암호화_키가_없으면_글_대화에_답하지_않는다() {
        // given
        ADMIN.sql("""
                insert into public.privacy_consents (user_id, version, privacy_accepted, sensitive_accepted)
                values (:u, :v, true, true)""")
                .param("u", userId).param("v", CONSENT_VERSION).update();

        // when
        HttpResponse<String> response = post("/api/chat", "{\"messages\":[{\"role\":\"user\",\"content\":\"안녕\"}]}");

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertBody(response, PROTECTION_UNAVAILABLE);
    }
}
