package ur.here.common.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PromptSectionsTest {

    private static final List<String> HEADINGS = List.of("정체성", "성격");
    private static final Map<String, Set<String>> VARIABLES = Map.of("정체성", Set.of("name"));

    @Test
    void 제목으로_문단을_찾는다() {
        // given
        String text = "## 정체성\n\n너는 {{name}}이다.\n\n## 성격\n\n느긋해.\n말수가 적어.\n";

        // when
        PromptSections sections = PromptSections.parse("test", text, HEADINGS, VARIABLES);

        // then
        assertThat(sections.get("정체성")).isEqualTo("너는 {{name}}이다.");
        assertThat(sections.get("성격")).isEqualTo("느긋해.\n말수가 적어.");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "머리말\n## 정체성\n{{name}}\n## 성격\n느긋해.",
            "## 정체성\n{{name}}",
            "## 정체성\n{{name}}\n## 성격\n느긋해.\n## 취미\n산책",
            "## 정체성\n{{name}}\n## 성격\n느긋해.\n## 성격\n급해.",
            "## 정체성\n{{name}}\n## 성격\n",
            "## 정체성\n이름이 없다.\n## 성격\n느긋해.",
            "## 정체성\n{{name}} {{other}}\n## 성격\n느긋해.",
            "## 정체성\n{{name}}\n## 성격\n느긋해. {{"
    })
    void 제목이나_바꿔_넣을_자리가_약속과_다르면_읽지_못한다(String text) {
        // when / then
        assertThatThrownBy(() -> PromptSections.parse("test", text, HEADINGS, VARIABLES))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 값_안에_바꿔_넣을_자리_모양이_있어도_다시_바꾸지_않는다() {
        // given
        Map<String, String> values = Map.of("name", "{{memo}} $1", "memo", "비밀");

        // when
        String filled = PromptSections.fill("너는 {{name}}이다.", values);

        // then
        assertThat(filled).isEqualTo("너는 {{memo}} $1이다.");
    }

    @Test
    void 넣을_값이_빠지면_지시문을_만들지_않는다() {
        // when / then
        assertThatThrownBy(() -> PromptSections.fill("너는 {{name}}이다.", Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
