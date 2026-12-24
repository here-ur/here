package ur.here.common.request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import ur.here.common.exception.ErrorCode;
import ur.here.common.exception.GlobalExceptionHandler;

class RequestBodyRuleTest {

    private static final String JSON = "application/json; charset=utf-8";

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new BodyController())
                .setControllerAdvice(new GlobalExceptionHandler(), new RequestBodyLimitAdvice())
                .build();
    }

    @Test
    void 정한_크기까지의_본문을_받는다() throws Exception {
        // given
        String body = "{\"a\":\"12\"}";

        // when
        MockHttpServletResponse response = send("/small", JSON, body);

        // then
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("12");
    }

    @Test
    void 정한_크기를_1바이트라도_넘으면_거절한다() throws Exception {
        // when
        MockHttpServletResponse response = send("/small", JSON, "{\"a\":\"123\"}");

        // then
        assertFailure(response, ErrorCode.BODY_TOO_LARGE);
    }

    @Test
    void JSON이라고_밝히지_않은_본문은_받지_않는다() throws Exception {
        // when / then
        assertFailure(send("/small", null, "{}"), ErrorCode.JSON_REQUIRED);
        assertFailure(send("/small", "text/plain", "{}"), ErrorCode.JSON_REQUIRED);
        assertFailure(send("/small", "application/json5", "{}"), ErrorCode.JSON_REQUIRED);
    }

    @Test
    void 비었거나_깨진_본문은_거절한다() throws Exception {
        // when / then
        assertFailure(send("/small", JSON, ""), ErrorCode.INVALID_BODY);
        assertFailure(send("/small", JSON, "{\"a\":"), ErrorCode.INVALID_BODY);
    }

    @Test
    void JSON이지만_값의_형식이_다르면_그_API의_문구로_거절한다() throws Exception {
        // when / then
        assertFailure(send("/small", JSON, "[]"), ErrorCode.INVALID_CALL);
        assertFailure(send("/small", JSON, "null"), ErrorCode.INVALID_CALL);
    }

    @Test
    void 정한_시간_안에_다_받지_못하면_거절한다() throws Exception {
        // when
        MockHttpServletResponse response = send("/no-time", JSON, "{}");

        // then
        assertFailure(response, ErrorCode.BODY_TIMEOUT);
    }

    private MockHttpServletResponse send(String path, String contentType, String body) throws Exception {
        MockHttpServletRequestBuilder request = post(path).content(body.getBytes(StandardCharsets.UTF_8));
        if (contentType != null) {
            request.contentType(contentType);
        }
        return mvc.perform(request).andReturn().getResponse();
    }

    private static void assertFailure(MockHttpServletResponse response, ErrorCode expected) throws Exception {
        assertThat(response.getStatus()).isEqualTo(expected.getStatus().value());
        assertThat(response.getContentAsString(StandardCharsets.UTF_8)).contains(expected.getMessage());
    }

    @RestController
    static class BodyController {

        @PostMapping("/small")
        String small(@RequestBody SmallRequest request) {
            return request.getA();
        }

        @PostMapping("/no-time")
        String noTime(@RequestBody NoTimeRequest request) {
            return "";
        }
    }

    @Getter
    @NoArgsConstructor(access = AccessLevel.PRIVATE)
    @RequestBodyRule(maxBytes = 10, invalid = ErrorCode.INVALID_CALL)
    static class SmallRequest {

        private String a;
    }

    @NoArgsConstructor(access = AccessLevel.PRIVATE)
    @RequestBodyRule(timeoutSeconds = 0)
    static class NoTimeRequest {
    }
}
