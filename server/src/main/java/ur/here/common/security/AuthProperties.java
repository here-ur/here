package ur.here.common.security;

import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import java.text.ParseException;
import java.util.Objects;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 로그인 토큰을 누가 발급했는지에 대한 설정.
 * 서명 키(here.auth.signing-key)가 없으면 Supabase Auth가 발급한 토큰을, 있으면 우리가 발급한 토큰만 믿는다.
 * 생성자 하나로 설정을 받아(생성자 바인딩) 만든 뒤에는 바뀌지 않는다.
 */
@Getter
@ToString
@ConfigurationProperties("here.auth")
public final class AuthProperties {

    /** 토큰의 발급자(iss)와 정확히 같아야 하는 값 (Supabase: {프로젝트 주소}/auth/v1) */
    private final String issuer;
    /** 서명 공개 키 목록 주소 */
    private final String jwkSetUri;
    /** 토큰의 대상(aud). 로그인한 사용자는 authenticated */
    private final String audience;

    /** access token 서명 키. 비밀값이라 toString에 넣지 않는다 */
    @Getter(AccessLevel.NONE)
    @ToString.Exclude
    private final ECKey signingKey;

    public AuthProperties(String issuer, String jwkSetUri, String audience, String signingKey) {
        this.issuer = Objects.requireNonNull(issuer, "here.auth.issuer");
        this.jwkSetUri = Objects.requireNonNull(jwkSetUri, "here.auth.jwk-set-uri");
        this.audience = audience == null ? "authenticated" : audience;
        this.signingKey = signingKey == null || signingKey.isBlank() ? null : parseSigningKey(signingKey);
    }

    public Optional<ECKey> findSigningKey() {
        return Optional.ofNullable(signingKey);
    }

    /** 개인 키가 든 P-256 JWK(JSON). 잘못된 키면 서버가 뜨지 않게 한다. 예외에 키 내용을 남기지 않는다 */
    private static ECKey parseSigningKey(String jwkJson) {
        try {
            ECKey key = ECKey.parse(jwkJson);
            boolean usable = key.isPrivate() && Curve.P_256.equals(key.getCurve()) && key.getKeyID() != null;
            if (usable) {
                return key;
            }
        } catch (ParseException e) {
            // 아래에서 같은 문구로 알린다
        }
        throw new IllegalArgumentException("here.auth.signing-key: kid가 있는 P-256 개인 키(JWK)가 아님");
    }
}
