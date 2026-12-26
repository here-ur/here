package ur.here.auth.infrastructure;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.auth.service.port.AccessTokenIssuer;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.security.AuthProperties;

/**
 * access token(JWT)을 우리 키로 서명한다. 알고리즘은 ES256으로 고정이다.
 * 내용은 누구나 읽을 수 있으므로 회원 ID와 세션 ID만 넣는다.
 */
@RequiredArgsConstructor
@Component
class JwtAccessTokenIssuer implements AccessTokenIssuer {

    private static final String SESSION_ID_CLAIM = "sid";

    private final AuthProperties authProperties;
    private final Clock clock;

    @Override
    public String issue(UUID userId, UUID sessionId) {
        ECKey signingKey = authProperties.findSigningKey()
                .orElseThrow(() -> new BusinessException(ErrorCode.LOGIN_UNAVAILABLE));
        Instant now = clock.instant();
        Instant expiresAt = now.plus(VALID_FOR);
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.ES256)
                .keyID(signingKey.getKeyID())
                .build();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(authProperties.getIssuer())
                .audience(authProperties.getAudience())
                .subject(userId.toString())
                .claim(SESSION_ID_CLAIM, sessionId.toString())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(expiresAt))
                .build();
        SignedJWT accessToken = new SignedJWT(header, claims);
        try {
            ECDSASigner signer = new ECDSASigner(signingKey);
            accessToken.sign(signer);
        } catch (JOSEException e) {
            throw new BusinessException(ErrorCode.LOGIN_UNAVAILABLE, e);
        }
        return accessToken.serialize();
    }
}
