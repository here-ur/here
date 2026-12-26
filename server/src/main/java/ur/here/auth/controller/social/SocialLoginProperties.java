package ur.here.auth.controller.social;

import lombok.Getter;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 카카오·구글 로그인 설정(here.login). 로그인을 켰는데 빠진 값이 있으면 서버가 뜨지 않는다.
 */
@Getter
@ConfigurationProperties("here.login")
final class SocialLoginProperties {

    /** 이 서버의 바깥 주소(예: https://api.here-ur.com). 카카오·구글이 돌려보낼 주소를 여기서 만든다 */
    private final String apiOrigin;
    private final Provider kakao;
    private final Provider google;

    SocialLoginProperties(String apiOrigin, Provider kakao, Provider google) {
        this.apiOrigin = required(apiOrigin, "here.login.api-origin");
        this.kakao = kakao;
        this.google = google;
    }

    private static String required(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + ": 값이 없음");
        }
        return value.strip();
    }

    @Getter
    @ToString
    static final class Provider {

        private final String clientId;
        /** 비밀값이라 toString에 넣지 않는다 */
        @ToString.Exclude
        private final String clientSecret;
        private final String issuer;
        private final String authorizationUri;
        private final String tokenUri;
        private final String jwkSetUri;

        Provider(String clientId, String clientSecret, String issuer, String authorizationUri, String tokenUri,
                String jwkSetUri) {
            this.clientId = required(clientId, "client-id");
            this.clientSecret = required(clientSecret, "client-secret");
            this.issuer = issuer;
            this.authorizationUri = authorizationUri;
            this.tokenUri = tokenUri;
            this.jwkSetUri = jwkSetUri;
        }
    }
}
