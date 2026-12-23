package ur.here.common.request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

class JsonBodyReaderTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final JsonBodyReader jsonBodyReader = new JsonBodyReader(JsonMapper.builder().build());

    @Test
    void 정한_크기까지의_JSON을_읽는다() {
        // given
        byte[] body = "{\"말\":\"안녕\"}".getBytes(StandardCharsets.UTF_8);

        // when
        JsonNode json = jsonBodyReader.read(requestOf("application/json; charset=utf-8", body), body.length, TIMEOUT);

        // then
        assertThat(json.path("말").asString()).isEqualTo("안녕");
    }

    @Test
    void 정한_크기를_1바이트라도_넘으면_거절한다() {
        // given
        byte[] body = "{\"a\":1}".getBytes(StandardCharsets.UTF_8);

        // when / then
        assertFailure(() -> jsonBodyReader.read(requestOf("application/json", body), body.length - 1, TIMEOUT),
                ErrorCode.BODY_TOO_LARGE);
    }

    @Test
    void JSON이라고_밝히지_않은_본문은_읽지_않는다() {
        // given
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);

        // when / then
        assertFailure(() -> jsonBodyReader.readSmall(requestOf(null, body)), ErrorCode.JSON_REQUIRED);
        assertFailure(() -> jsonBodyReader.readSmall(requestOf("text/plain", body)), ErrorCode.JSON_REQUIRED);
        assertFailure(() -> jsonBodyReader.readSmall(requestOf("application/json5", body)), ErrorCode.JSON_REQUIRED);
    }

    @Test
    void 비었거나_깨진_본문은_거절한다() {
        // given
        byte[] empty = new byte[0];
        byte[] brokenJson = "{\"a\":".getBytes(StandardCharsets.UTF_8);
        byte[] brokenLetter = {'"', (byte) 0xff, '"'};

        // when / then
        assertFailure(() -> jsonBodyReader.readSmall(requestOf("application/json", empty)), ErrorCode.INVALID_BODY);
        assertFailure(() -> jsonBodyReader.readSmall(requestOf("application/json", brokenJson)), ErrorCode.INVALID_BODY);
        assertFailure(() -> jsonBodyReader.readSmall(requestOf("application/json", brokenLetter)), ErrorCode.INVALID_BODY);
    }

    @Test
    void JSON_뒤에_다른_글자가_더_있으면_거절한다() {
        // given
        byte[] body = "{} {}".getBytes(StandardCharsets.UTF_8);

        // when / then
        assertFailure(() -> jsonBodyReader.readSmall(requestOf("application/json", body)), ErrorCode.INVALID_BODY);
    }

    @Test
    void 정한_시간_안에_다_받지_못하면_거절한다() {
        // given
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);

        // when / then
        assertFailure(() -> jsonBodyReader.read(requestOf("application/json", body), 1024, Duration.ZERO),
                ErrorCode.BODY_TIMEOUT);
    }

    private static MockHttpServletRequest requestOf(String contentType, byte[] body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/test");
        request.setContentType(contentType);
        request.setContent(body);
        return request;
    }

    private static void assertFailure(ThrowingCallable read, ErrorCode expected) {
        assertThatThrownBy(read)
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }
}
