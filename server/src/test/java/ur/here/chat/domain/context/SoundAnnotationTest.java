package ur.here.chat.domain.context;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SoundAnnotationTest {

    @ParameterizedTest
    @ValueSource(strings = {"[lip smack]", "(한숨)", "[Lip-Smack].", "（숨소리）", "[ clicking ]", "[배경_소음]", "[기침"})
    void 소리_표시만_있으면_말로_보지_않는다(String text) {
        // when
        boolean onlySound = SoundAnnotation.isOnly(text);

        // then
        assertThat(onlySound).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"한숨", "(웃음)", "(noise) 네", "[silence]라고 적혀 있었어", "[]", ""})
    void 회원이_한_말은_소리_표시로_보지_않는다(String text) {
        // when
        boolean onlySound = SoundAnnotation.isOnly(text);

        // then
        assertThat(onlySound).isFalse();
    }
}
