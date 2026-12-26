package ur.here.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import org.junit.jupiter.api.Test;

class AuthPropertiesTest {

    @Test
    void 서명_키가_비어_있으면_없는_것으로_본다() {
        // given / when
        AuthProperties authProperties = propertiesWith("");

        // then
        assertThat(authProperties.findSigningKey()).isEmpty();
    }

    @Test
    void 공개_키만_넣으면_서버가_뜨지_않는다() throws Exception {
        // given
        ECKey key = new ECKeyGenerator(Curve.P_256).keyID("k1").generate();
        String publicKeyOnly = key.toPublicJWK().toJSONString();

        // when / then
        assertThatThrownBy(() -> propertiesWith(publicKeyOnly)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 잘못된_키의_내용은_오류_문구에_남지_않는다() {
        // given
        String brokenKey = "{\"kty\":\"EC\",\"d\":\"secret-value\"";

        // when / then
        assertThatThrownBy(() -> propertiesWith(brokenKey))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("secret-value")
                .hasNoCause();
    }

    @Test
    void 서명_키는_문자열로_찍어도_보이지_않는다() throws Exception {
        // given
        ECKey key = new ECKeyGenerator(Curve.P_256).keyID("k1").generate();

        // when
        String printed = propertiesWith(key.toJSONString()).toString();

        // then
        assertThat(printed).doesNotContain(key.getD().toString()).doesNotContain("signingKey");
    }

    private static AuthProperties propertiesWith(String signingKey) {
        return new AuthProperties("https://api.test", "https://api.test/jwks.json", null, signingKey);
    }
}
