package ur.here.common.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * 테스트용 토큰 발급기. Supabase Auth와 같은 모양(ES256, iss, aud=authenticated, sub=회원 ID)의 토큰을 만든다.
 */
public final class TestTokens {

    private final ECKey signingKey;
    private final String issuer;

    private TestTokens(ECKey signingKey, String issuer) {
        this.signingKey = signingKey;
        this.issuer = issuer;
    }

    public static TestTokens issuedBy(String issuer) {
        return new TestTokens(newKey("test-key"), issuer);
    }

    /** 다른 키로 서명하는 발급기(위조 토큰 시험용). 키 ID는 같게 해서 키 ID만으로 통과하지 않는지 본다. */
    TestTokens withForeignKey() {
        return new TestTokens(newKey(signingKey.getKeyID()), issuer);
    }

    public String publicJwks() {
        return new JWKSet(signingKey.toPublicJWK()).toString();
    }

    public String validFor(UUID userId) {
        return sign(c -> c.subject(userId.toString()));
    }

    String sign(UnaryOperator<JWTClaimsSet.Builder> customize) {
        Instant now = Instant.now();
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .audience(List.of("authenticated"))
                .claim("role", "authenticated")
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(3600)));
        try {
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(signingKey.getKeyID()).build(),
                    customize.apply(claims).build());
            jwt.sign(new ECDSASigner(signingKey));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 알고리즘 바꿔치기 시험용: 공개 키를 아는 사람이 HS256으로 만든 토큰 */
    String hs256For(UUID userId) {
        try {
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .issuer(issuer).audience(List.of("authenticated")).subject(userId.toString())
                    .expirationTime(Date.from(Instant.now().plusSeconds(3600))).build();
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
            jwt.sign(new MACSigner("0123456789abcdef0123456789abcdef".getBytes()));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 서명 없는 토큰(alg: none) */
    String unsignedFor(UUID userId) {
        String header = base64("{\"alg\":\"none\",\"typ\":\"JWT\"}");
        String payload = base64("{\"iss\":\"" + issuer + "\",\"aud\":[\"authenticated\"],\"sub\":\"" + userId
                + "\",\"exp\":" + Instant.now().plusSeconds(3600).getEpochSecond() + "}");
        return header + "." + payload + ".";
    }

    private static String base64(String json) {
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes());
    }

    private static ECKey newKey(String keyId) {
        try {
            return new ECKeyGenerator(Curve.P_256).keyID(keyId).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }
}
