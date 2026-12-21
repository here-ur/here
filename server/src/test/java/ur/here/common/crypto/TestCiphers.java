package ur.here.common.crypto;

import java.util.Map;

/**
 * 테스트용 암호화. docs/ENCRYPTION.md의 고정 테스트 벡터 키(Next 테스트와 같음)를 쓴다.
 */
public final class TestCiphers {

    /** bytes 0x00..0x1f */
    public static final String KEY_1 = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";
    /** bytes 0x20..0x3f */
    public static final String HMAC_KEY = "ICEiIyQlJicoKSorLC0uLzAxMjM0NTY3ODk6Ozw9Pj8=";

    private TestCiphers() {
    }

    /** 키 1 하나로 암호화 */
    public static FieldCipher vectorKeys() {
        CryptoProperties properties = new CryptoProperties(1, Map.of(1, KEY_1), HMAC_KEY);
        return new AesGcmFieldCipher(properties);
    }

    /** 키가 없는 암호화(쓰면 실패) */
    public static FieldCipher withoutKeys() {
        CryptoProperties properties = new CryptoProperties(null, Map.of(), null);
        return new AesGcmFieldCipher(properties);
    }
}
