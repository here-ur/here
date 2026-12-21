package ur.here.common.crypto;

import java.util.Map;
import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 대화 암호화 키. 홈서버에서는 비밀값 파일로만 받는다(파일 이름 = 설정 이름).
 * - here.crypto.keys.<버전>: 버전별 암호화 키(base64 32바이트). 예전 버전 키도 남겨 둬야 옛 행을 읽는다
 * - here.crypto.current-key-version: 새로 암호화할 때 쓰는 버전
 * - here.crypto.hmac-key: 내용 해시 키(base64 32바이트)
 * 없어도 서버는 뜨고, 암호화가 필요한 기능을 처음 쓸 때 실패한다.
 */
@Getter
@ConfigurationProperties("here.crypto")
public class CryptoProperties {

    private final Integer currentKeyVersion;
    private final Map<Integer, String> keys;
    private final String hmacKey;

    public CryptoProperties(Integer currentKeyVersion, Map<Integer, String> keys, String hmacKey) {
        this.currentKeyVersion = currentKeyVersion;
        this.keys = keys == null ? Map.of() : Map.copyOf(keys);
        this.hmacKey = hmacKey;
    }
}
