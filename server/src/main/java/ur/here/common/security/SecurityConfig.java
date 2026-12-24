package ur.here.common.security;

import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import ur.here.member.service.port.MemberRepository;

/**
 * 모든 요청은 기본으로 로그인이 필요하다(deny by default). 열어 두는 것은 헬스 체크와 아직 닫혀 있는 편지 API뿐이다.
 * 토큰은 서명 공개 키(JWKS)로 직접 검증하고, 알고리즘은 ES256 하나로 고정한다(다른 알고리즘·alg:none 거절).
 * 발급자(issuer)만 바꾸면 Supabase 토큰 → Spring 자체 토큰으로 넘어갈 수 있다.
 */
@Configuration
@EnableConfigurationProperties(AuthProperties.class)
class SecurityConfig implements WebMvcConfigurer {

    // 공개 키를 받아 올 때 기다리는 시간. 길게 기다리면 모든 요청이 같이 멈춘다.
    private static final int JWKS_TIMEOUT_MS = 3000;
    private static final int JWKS_SIZE_LIMIT = 64 * 1024;
    private static final long JWKS_OUTAGE_TOLERANCE_MS = 60 * 60 * 1000L;

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtDecoder jwtDecoder, MemberRepository members,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) throws Exception {
        // 필터에서 난 실패도 GlobalExceptionHandler가 응답하도록 Spring MVC 예외 처리 경로로 넘긴다
        AuthFailureHandler failures = new AuthFailureHandler(resolver);
        http
                // 회원 정보가 담긴 응답을 브라우저·중간 서버가 저장하지 않게, 모든 응답에 한 번에 붙인다
                .headers(h -> h
                        .cacheControl(c -> c.disable())
                        .addHeaderWriter(new StaticHeadersWriter(HttpHeaders.CACHE_CONTROL, "no-store")))
                .csrf(csrf -> csrf.disable()) // 쿠키 세션이 없고 Authorization 헤더로만 인증한다
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(f -> f.disable())
                .httpBasic(b -> b.disable())
                .logout(l -> l.disable())
                .requestCache(c -> c.disable())
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        // 준비 중이라 누가 불러도 404다. 기능을 열 때 이 줄을 지운다
                        .requestMatchers(HttpMethod.POST, "/api/report-letter").permitAll()
                        // 크론 작업용 경로는 작업 토큰 확인을 만들기 전까지 막아 둔다
                        .requestMatchers("/api/internal/**").denyAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(rs -> rs
                        .bearerTokenResolver(new HereBearerTokenResolver())
                        .authenticationEntryPoint(failures)
                        .accessDeniedHandler(failures)
                        .jwt(jwt -> jwt.decoder(jwtDecoder))
                        // 기본 처리기는 '확인하는 쪽 장애'를 응답 대신 다시 던져 Tomcat 오류(→ 401)로 바뀐다. 직접 응답한다.
                        .withObjectPostProcessor(new ObjectPostProcessor<BearerTokenAuthenticationFilter>() {
                            @Override
                            public <O extends BearerTokenAuthenticationFilter> O postProcess(O filter) {
                                filter.setAuthenticationFailureHandler(failures::commence);
                                return filter;
                            }
                        }))
                .exceptionHandling(e -> e.authenticationEntryPoint(failures).accessDeniedHandler(failures))
                .addFilterAfter(new MemberGateFilter(members, resolver), BearerTokenAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    JwtDecoder jwtDecoder(AuthProperties properties) throws MalformedURLException {
        URL jwkSetUrl = URI.create(properties.getJwkSetUri()).toURL();
        DefaultResourceRetriever retriever = new DefaultResourceRetriever(JWKS_TIMEOUT_MS, JWKS_TIMEOUT_MS, JWKS_SIZE_LIMIT);
        JWKSource<SecurityContext> keys = JWKSourceBuilder
                .create(jwkSetUrl, retriever)
                // 기본으로 키를 캐시하고, 모르는 키 ID가 오면 다시 받아 온다(키 교체 대응).
                // 발급자 쪽 공개 키 주소가 잠깐 장애여도 받아 둔 키로 최대 1시간 버틴다(그동안 모든 API가 503이 되지 않게).
                .outageTolerant(JWKS_OUTAGE_TOLERANCE_MS)
                .build();
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSource(keys)
                .jwsAlgorithm(SignatureAlgorithm.ES256)
                .build();
        OAuth2TokenValidator<Jwt> validator = validator(properties);
        decoder.setJwtValidator(validator);
        return decoder;
    }

    static OAuth2TokenValidator<Jwt> validator(AuthProperties properties) {
        // 만료·발급 전 시각, 발급자, 대상(aud)을 모두 확인한다
        OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<List<String>>(
                "aud", aud -> aud != null && aud.contains(properties.getAudience()));
        OAuth2TokenValidator<Jwt> timeAndIssuer = JwtValidators.createDefaultWithIssuer(properties.getIssuer());
        return new DelegatingOAuth2TokenValidator<>(timeAndIssuer, audience);
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new AuthenticatedMemberArgumentResolver());
        resolvers.add(new AuthenticatedAccountArgumentResolver());
    }
}
