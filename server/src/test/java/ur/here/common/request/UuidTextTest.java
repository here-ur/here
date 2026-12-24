package ur.here.common.request;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class UuidTextTest {

    @Test
    void UUID_형식의_글자를_읽는다() {
        // given
        String text = "00000000-0000-4000-8000-00000000000A";

        // when
        Optional<UUID> uuid = UuidText.find(text);

        // then
        assertThat(uuid).contains(UUID.fromString(text));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "1-1-1-1-1", "------------------------------------", "00000000-0000-4000-8000-00000000000g"})
    void 형식이_다른_글자는_읽지_않는다(String text) {
        // when
        Optional<UUID> uuid = UuidText.find(text);

        // then
        assertThat(uuid).isEmpty();
    }
}
