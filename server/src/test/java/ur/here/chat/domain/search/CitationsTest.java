package ur.here.chat.domain.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class CitationsTest {

    @Test
    void 링크는_글자만_남기고_주소를_지운다() {
        // given / when
        String text = Citations.removeFrom("오늘은 [맑아](https://weather.example.com/seoul). https://a.com");

        // then
        assertThat(text).isEqualTo("오늘은 맑아.");
    }

    @Test
    void 답에_이미_적힌_주소는_출처로_다시_붙이지_않는다() {
        // given
        WebSource written = WebSource.find("적힌 글", "https://a.com/1").orElseThrow();
        WebSource missing = WebSource.find("빠진 글", "https://b.com/2").orElseThrow();

        // when
        String citations = Citations.format(List.of(written, missing), "https://a.com/1 에서 봤어");

        // then
        assertThat(citations).contains("https://b.com/2").doesNotContain("https://a.com/1");
    }
}
