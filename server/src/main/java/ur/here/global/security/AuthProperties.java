package ur.here.global.security;

import java.util.Objects;
import lombok.Getter;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 로그인 토큰을 누가 발급했는지에 대한 설정. 지금은 Supabase Auth, 로그인을 옮기면 Spring이 발급자가 된다.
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

    public AuthProperties(String issuer, String jwkSetUri, String audience) {
        this.issuer = Objects.requireNonNull(issuer, "here.auth.issuer");
        this.jwkSetUri = Objects.requireNonNull(jwkSetUri, "here.auth.jwk-set-uri");
        this.audience = audience == null ? "authenticated" : audience;
    }
}
