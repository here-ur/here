package ur.here.auth.controller.social;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenDecoderFactory;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenValidator;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.security.oauth2.core.oidc.IdTokenClaimNames;
import org.springframework.security.oauth2.core.oidc.OidcScopes;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;
import ur.here.auth.controller.port.SocialLoginService;
import ur.here.common.security.AuthProperties;
import ur.here.common.security.WebProperties;

/**
 * 카카오·구글 로그인 주소 두 개만 맡는 보안 설정. 나머지 API는 common/security/SecurityConfig가 맡는다.
 * state·nonce·PKCE·ID 토큰 확인은 Spring Security가 한다.
 */
@Configuration
@ConditionalOnProperty(name = "here.login.enabled", havingValue = "true")
@EnableConfigurationProperties(SocialLoginProperties.class)
class SocialLoginConfig {

    /** 두 곳 말고는 이 설정이 맡지 않는다(기본 보안 설정이 401로 막는다) */
    private static final String PROVIDERS = "/{provider:kakao|google}";
    private static final String LOGIN_PATH = "/api/auth/login";
    private static final String CALLBACK_PATH = "/api/auth/callback";

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    @Order(1) // 주소를 가리지 않는 기본 보안 설정보다 먼저 본다
    SecurityFilterChain socialLoginFilterChain(HttpSecurity http, ClientRegistrationRepository socialProviders,
            SocialLoginService socialLoginService, AuthProperties authProperties, WebProperties webProperties, Clock clock)
            throws Exception {
        requireLoginSettings(authProperties, webProperties);
        String appOrigin = webProperties.getAllowedOrigins().getFirst();
        SocialLoginResultHandler resultHandler = new SocialLoginResultHandler(socialLoginService, appOrigin);
        SocialLoginLimitFilter limitFilter = new SocialLoginLimitFilter(resultHandler, clock);
        http
                .securityMatcher(LOGIN_PATH + PROVIDERS, CALLBACK_PATH + PROVIDERS)
                .csrf(csrf -> csrf.disable()) // 다른 사이트가 시작한 로그인은 state가 막는다
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(c -> c.disable())
                .logout(l -> l.disable())
                .authorizeHttpRequests(a -> a.anyRequest().denyAll())
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.NOT_FOUND)))
                .oauth2Login(login -> login
                        .authorizationEndpoint(a -> a
                                .baseUri(LOGIN_PATH)
                                .authorizationRequestRepository(new LoginRequestCookieRepository(socialProviders)))
                        .redirectionEndpoint(r -> r.baseUri(CALLBACK_PATH + "/*"))
                        .tokenEndpoint(t -> t.accessTokenResponseClient(tokenClient()))
                        .authorizedClientRepository(new DiscardingAuthorizedClientRepository())
                        .successHandler(resultHandler)
                        .failureHandler(resultHandler))
                .addFilterBefore(limitFilter, OAuth2AuthorizationRequestRedirectFilter.class);
        return http.build();
    }

    @Bean
    ClientRegistrationRepository socialProviders(SocialLoginProperties properties) {
        ClientRegistration kakao = registration("kakao", properties.getKakao(), properties.getApiOrigin());
        ClientRegistration google = registration("google", properties.getGoogle(), properties.getApiOrigin());
        return new InMemoryClientRegistrationRepository(kakao, google);
    }

    /** ID 토큰을 확인하는 쪽. 기본 구현은 공개 키를 받을 때 시간 제한이 없어 직접 만든다 */
    @Bean
    JwtDecoderFactory<ClientRegistration> idTokenDecoderFactory(ClientRegistrationRepository socialProviders) {
        Map<String, JwtDecoder> decoders = new HashMap<>();
        for (String provider : new String[] {"kakao", "google"}) {
            ClientRegistration registration = socialProviders.findByRegistrationId(provider);
            decoders.put(provider, idTokenDecoder(registration));
        }
        return registration -> decoders.get(registration.getRegistrationId());
    }

    private static void requireLoginSettings(AuthProperties authProperties, WebProperties webProperties) {
        if (authProperties.findSigningKey().isEmpty()) {
            throw new IllegalStateException("here.login.enabled: here.auth.signing-key가 있어야 함");
        }
        if (webProperties.getAllowedOrigins().isEmpty()) {
            throw new IllegalStateException("here.login.enabled: here.web.allowed-origins가 있어야 함");
        }
    }

    /** openid만 요청한다. 이름·사진·이메일은 받지 않는다 */
    private static ClientRegistration registration(String name, SocialLoginProperties.Provider provider, String apiOrigin) {
        return ClientRegistration.withRegistrationId(name)
                .clientId(provider.getClientId())
                .clientSecret(provider.getClientSecret())
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(apiOrigin + CALLBACK_PATH + "/" + name)
                .scope(OidcScopes.OPENID)
                .issuerUri(provider.getIssuer())
                .authorizationUri(provider.getAuthorizationUri())
                .tokenUri(provider.getTokenUri())
                .jwkSetUri(provider.getJwkSetUri())
                .userNameAttributeName(IdTokenClaimNames.SUB)
                .build();
    }

    private static JwtDecoder idTokenDecoder(ClientRegistration registration) {
        RestTemplate restTemplate = new RestTemplate(requestFactory());
        String jwkSetUri = registration.getProviderDetails().getJwkSetUri();
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri)
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .restOperations(restTemplate)
                .build();
        OAuth2TokenValidator<Jwt> notExpired = new JwtTimestampValidator();
        OAuth2TokenValidator<Jwt> issuedForUs = new OidcIdTokenValidator(registration);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(notExpired, issuedForUs));
        decoder.setClaimSetConverter(OidcIdTokenDecoderFactory.createDefaultClaimTypeConverter());
        return decoder;
    }

    /** 코드를 토큰으로 바꾸는 쪽. 시간 제한만 다르고 나머지는 Spring Security 기본 구성과 같다 */
    private static OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> tokenClient() {
        RestClient restClient = RestClient.builder()
                .requestFactory(requestFactory())
                .configureMessageConverters(converters -> converters
                        .addCustomConverter(new FormHttpMessageConverter())
                        .addCustomConverter(new OAuth2AccessTokenResponseHttpMessageConverter()))
                .defaultStatusHandler(new OAuth2ErrorResponseErrorHandler())
                .build();
        RestClientAuthorizationCodeTokenResponseClient tokenClient = new RestClientAuthorizationCodeTokenResponseClient();
        tokenClient.setRestClient(restClient);
        return tokenClient;
    }

    private static ClientHttpRequestFactory requestFactory() {
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        return requestFactory;
    }
}
