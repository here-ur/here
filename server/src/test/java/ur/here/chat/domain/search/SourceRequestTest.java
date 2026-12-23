package ur.here.chat.domain.search;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SourceRequestTest {

    @ParameterizedTest
    @ValueSource(strings = {"출처도 알려줘", "링크 줘", "공식　문서 보여줘", "show me the sources"})
    void 출처를_달라는_말을_알아본다(String message) {
        // given / when
        boolean requested = SourceRequest.isIn(message);

        // then
        assertThat(requested).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"오늘 날씨 어때?", "출처는 필요 없어", "링크드인 가입했어"})
    void 출처를_달라는_말이_아니면_요청으로_보지_않는다(String message) {
        // given / when
        boolean requested = SourceRequest.isIn(message);

        // then
        assertThat(requested).isFalse();
    }
}
