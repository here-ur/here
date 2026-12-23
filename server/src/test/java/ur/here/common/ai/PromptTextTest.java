package ur.here.common.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class PromptTextTest {

    @Test
    void 줄바꿈_한_번은_공백으로_잇는다() {
        // given
        String raw = "첫 문장이야.\n둘째 문장이야.\n";

        // when
        String text = PromptText.join(raw);

        // then
        assertThat(text).isEqualTo("첫 문장이야. 둘째 문장이야.");
    }

    @Test
    void 빈_줄은_문단을_나눈다() {
        // given
        String raw = "첫 문단.\n이어지는 줄.\n\n둘째 문단.\n";

        // when
        String text = PromptText.join(raw);

        // then
        assertThat(text).isEqualTo("첫 문단. 이어지는 줄.\n둘째 문단.");
    }

    @Test
    void 제목과_목록이_있는_지시문은_줄바꿈을_그대로_둔다() {
        // when
        String text = PromptText.loadAsWritten("prompts/report-sky.md");

        // then
        assertThat(text).contains("고칠 수 있어.\n\n## 입력\n- 날짜별로").endsWith("한 번씩만 답해.");
    }

    @Test
    void 없는_지시문_파일은_읽지_못한다() {
        // when / then
        assertThatThrownBy(() -> PromptText.load("prompts/없는-파일.md"))
                .isInstanceOf(IllegalStateException.class);
    }
}
