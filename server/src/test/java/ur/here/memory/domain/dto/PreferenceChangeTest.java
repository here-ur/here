package ur.here.memory.domain.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import ur.here.memory.domain.enums.PreferenceKey;
import ur.here.memory.domain.enums.PreferenceValue;

class PreferenceChangeTest {

    @Test
    void 선호는_Next와_같은_JSON으로_저장한다() {
        // given
        PreferenceChange change = PreferenceChange.to(PreferenceValue.LISTEN_FIRST);
        PreferenceChange reset = PreferenceChange.reset(PreferenceKey.SUPPORT);

        // when / then
        assertThat(change.toPayload()).isEqualTo("{\"support\":\"listen_first\"}");
        assertThat(reset.toPayload()).isEqualTo("{}");
    }

    @ParameterizedTest
    @EnumSource(PreferenceValue.class)
    void 저장한_JSON에서_같은_선호를_읽는다(PreferenceValue preferenceValue) {
        // given
        PreferenceChange change = PreferenceChange.to(preferenceValue);

        // when
        Optional<PreferenceChange> found = PreferenceChange.fromPayload(preferenceValue.getKey(), change.toPayload());

        // then
        assertThat(found).contains(change);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "null", "[]", "\"listen_first\"", "{\"text\":\"raw\"}", "{\"support\":null}", "{\"support\":\"welcome\"}",
            "{\"suggestions\":\"welcome\"}", "{\"support\":\"advice_welcome\",\"unrelated\":true}"
    })
    void 이_항목에_허용된_값이_아니면_받지_않는다(String payload) {
        // when
        Optional<PreferenceChange> found = PreferenceChange.fromPayload(PreferenceKey.SUPPORT, payload);

        // then
        assertThat(found).isEmpty();
    }
}
