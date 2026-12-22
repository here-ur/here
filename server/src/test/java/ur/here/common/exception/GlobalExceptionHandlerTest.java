package ur.here.common.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new FailingController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 정해진_실패는_상태코드와_문구를_그대로_돌려준다() throws Exception {
        // given / when
        MvcResult result = mvc.perform(get("/test/api-exception")).andReturn();

        // then
        assertThat(result.getResponse().getStatus()).isEqualTo(401);
        assertThat(result.getResponse().getContentAsString()).isEqualTo("{\"error\":\"로그인이 필요해요.\"}");
        assertThat(result.getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    void 앱이_구분해야_하는_실패는_code도_함께_돌려준다() throws Exception {
        // given / when
        MvcResult result = mvc.perform(get("/test/with-code")).andReturn();

        // then
        assertThat(result.getResponse().getContentAsString()).isEqualTo(
                "{\"code\":\"consent_required\",\"error\":\"" + ErrorCode.CONSENT_REQUIRED.getMessage() + "\"}");
    }

    @Test
    void 예상하지_못한_예외는_내부_정보_없이_같은_문구로만_답한다() throws Exception {
        // given / when
        MvcResult result = mvc.perform(get("/test/unexpected")).andReturn();

        // then
        String body = result.getResponse().getContentAsString();
        assertThat(result.getResponse().getStatus()).isEqualTo(500);
        assertThat(body).isEqualTo("{\"error\":\"" + ErrorCode.INTERNAL_ERROR.getMessage() + "\"}");
        assertThat(body).doesNotContain("SECRET", "Exception", "ur.here");
    }

    @Test
    void 본문을_읽을_수_없는_요청은_400으로_답한다() throws Exception {
        // given / when
        MvcResult result = mvc.perform(post("/test/body").contentType(MediaType.APPLICATION_JSON).content("{not json")).andReturn();

        // then
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(result.getResponse().getContentAsString()).isEqualTo("{\"error\":\"" + ErrorCode.BAD_REQUEST.getMessage() + "\"}");
    }

    @RestController
    static class FailingController {

        @GetMapping("/test/api-exception")
        String apiException() {
            throw new BusinessException(ErrorCode.LOGIN_REQUIRED);
        }

        @GetMapping("/test/with-code")
        String withCode() {
            throw new BusinessException(ErrorCode.CONSENT_REQUIRED);
        }

        @GetMapping("/test/unexpected")
        String unexpected() {
            throw new IllegalStateException("SECRET internal detail");
        }

        @PostMapping("/test/body")
        String body(@RequestBody Map<String, Object> payload) {
            return "ok";
        }
    }
}
