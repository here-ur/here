package ur.here.common.security;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class WebPropertiesTest {

    @Test
    void 모든_주소를_허용하는_설정이면_서버가_뜨지_않는다() {
        // given
        List<String> everyOrigin = List.of("*");

        // when / then
        assertThatThrownBy(() -> new WebProperties(everyOrigin)).isInstanceOf(IllegalArgumentException.class);
    }
}
