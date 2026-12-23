package ur.here.chat.domain.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WebSourceTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "http://example.com",
            "https://user:pass@example.com",
            "https://localhost/admin",
            "https://127.0.0.1/",
            "https://192.168.0.1/",
            "https://intranet/",
            "javascript:alert(1)"
    })
    void 공개_https_주소가_아니면_출처로_쓰지_않는다(String url) {
        assertThat(WebSource.find("제목", url)).isEmpty();
    }

    @Test
    void 유입_표시만_지우고_나머지_주소는_그대로_둔다() {
        // given / when
        Optional<WebSource> source = WebSource.find("제목", "https://example.com/a?id=1&utm_source=openai&page=2");

        // then
        assertThat(source).get().extracting(WebSource::getUrl).isEqualTo("https://example.com/a?id=1&page=2");
    }

    @Test
    void 제목에서_링크를_깨뜨리는_글자를_지운다() {
        // given / when
        Optional<WebSource> source = WebSource.find("[좋은] <글>", "https://example.com/");

        // then
        assertThat(source).get().extracting(WebSource::getTitle).isEqualTo("좋은 글");
    }

    @Test
    void 제목이_비면_사이트_주소를_제목으로_쓴다() {
        // given / when
        Optional<WebSource> source = WebSource.find("", "https://example.com/a");

        // then
        assertThat(source).get().extracting(WebSource::getTitle).isEqualTo("example.com");
    }
}
