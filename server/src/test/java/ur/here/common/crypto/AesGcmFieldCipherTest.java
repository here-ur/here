package ur.here.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.Test;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

/**
 * Next(field-cipher.test.ts)와 같은 고정 테스트 벡터로 형식이 같은지 확인한다.
 * 이 값이 다르면 복사해 온 대화를 읽지 못한다.
 */
class AesGcmFieldCipherTest {

    private static final byte[] IV = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11};
    private static final String AAD_A = "conversation_messages.content:00000000-0000-4000-8000-000000000001";
    private static final String AAD_B = "conversation_messages.content:00000000-0000-4000-8000-000000000002";
    private static final String VECTOR_PLAIN = "안녕, 호야";
    private static final String VECTOR_CIPHER = "AAECAwQFBgcICQoLq5de8EBw7jtg2S9nJFVz1N6dCSSyah7Zv0bROHsm";
    private static final String VECTOR_HASH = "3f1f332dce0e12958c3c9d7d422ff172b4d8dced6a74db45ba7057b11fba81a6";

    private final AesGcmFieldCipher cipher = (AesGcmFieldCipher) TestCiphers.vectorKeys();

    @Test
    void 고정_키와_IV로_암호화하면_Next와_같은_값이_나온다() {
        // given / when
        EncryptedField encrypted = cipher.encrypt(VECTOR_PLAIN, AAD_A, IV);

        // then
        assertThat(encrypted.getValue()).isEqualTo(VECTOR_CIPHER);
        assertThat(encrypted.getKeyVersion()).isEqualTo(1);
    }

    @Test
    void Next가_암호화한_값을_푼다() {
        // given / when
        String plain = cipher.decrypt(VECTOR_CIPHER, 1, AAD_A);

        // then
        assertThat(plain).isEqualTo(VECTOR_PLAIN);
    }

    @Test
    void 내용_해시가_Next와_같다() {
        // given / when / then
        assertThat(cipher.contentHash(VECTOR_PLAIN)).isEqualTo(VECTOR_HASH);
    }

    @Test
    void 한글_이모지_긴_원문도_그대로_돌아온다() {
        for (String plain : new String[] {"", "오늘 좀 지쳤어 😮‍💨", "가".repeat(8000)}) {
            // given
            EncryptedField encrypted = cipher.encrypt(plain, AAD_A);

            // when
            String decrypted = cipher.decrypt(encrypted.getValue(), encrypted.getKeyVersion(), AAD_A);

            // then
            assertThat(decrypted).isEqualTo(plain);
        }
    }

    @Test
    void 같은_원문도_매번_다른_암호문이_된다() {
        // given / when
        String first = cipher.encrypt(VECTOR_PLAIN, AAD_A).getValue();
        String second = cipher.encrypt(VECTOR_PLAIN, AAD_A).getValue();

        // then: IV가 매번 달라서
        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void 암호문을_한_바이트라도_바꾸면_풀리지_않는다() {
        // given
        byte[] raw = Base64.getDecoder().decode(VECTOR_CIPHER);
        raw[14] ^= 1;
        String tampered = Base64.getEncoder().encodeToString(raw);

        // when / then
        assertThatThrownBy(() -> cipher.decrypt(tampered, 1, AAD_A))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.DATA_DECRYPT_FAILED);
    }

    @Test
    void 다른_회원의_행으로_옮긴_암호문은_풀리지_않는다() {
        // given / when / then
        assertThatThrownBy(() -> cipher.decrypt(VECTOR_CIPHER, 1, AAD_B))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.DATA_DECRYPT_FAILED);
    }

    @Test
    void 키_버전_0인_예전_평문_행은_그대로_돌려준다() {
        // given / when / then
        assertThat(cipher.decrypt("예전 평문", 0, AAD_A)).isEqualTo("예전 평문");
    }

    @Test
    void 키를_바꿔도_예전_키로_만든_행을_읽는다() {
        // given: 지금 키는 2, 예전 키 1도 남겨 둠
        String key2 = "QEFCQ0RFRkdISUpLTE1OT1BRUlNUVVZXWFlaW1xdXl8=";
        CryptoProperties rotated = new CryptoProperties(2, Map.of(1, TestCiphers.KEY_1, 2, key2), TestCiphers.HMAC_KEY);
        AesGcmFieldCipher afterRotation = new AesGcmFieldCipher(rotated);

        // when
        String old = afterRotation.decrypt(VECTOR_CIPHER, 1, AAD_A);
        EncryptedField fresh = afterRotation.encrypt(VECTOR_PLAIN, AAD_A);

        // then
        assertThat(old).isEqualTo(VECTOR_PLAIN);
        assertThat(fresh.getKeyVersion()).isEqualTo(2);
    }

    @Test
    void 모르는_키_버전이면_실패한다() {
        // given / when / then
        assertThatThrownBy(() -> cipher.decrypt(VECTOR_CIPHER, 9, AAD_A))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.DATA_PROTECTION_UNAVAILABLE);
    }

    @Test
    void 키가_없으면_평문으로_넘어가지_않고_실패한다() {
        // given
        AesGcmFieldCipher noKeys = new AesGcmFieldCipher(new CryptoProperties(null, null, null));

        // when / then
        assertThatThrownBy(() -> noKeys.encrypt(VECTOR_PLAIN, AAD_A))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.DATA_PROTECTION_UNAVAILABLE);
    }

    @Test
    void 비밀값_파일_끝의_줄바꿈은_무시한다() {
        // given: 파일로 받은 키에는 끝에 줄바꿈이 붙기 쉽다
        CryptoProperties withNewline = new CryptoProperties(1, Map.of(1, TestCiphers.KEY_1 + "\n"), TestCiphers.HMAC_KEY + "\n");
        AesGcmFieldCipher fromFiles = new AesGcmFieldCipher(withNewline);

        // when / then
        assertThat(fromFiles.decrypt(VECTOR_CIPHER, 1, AAD_A)).isEqualTo(VECTOR_PLAIN);
    }

    @Test
    void 키가_있으면_준비된_것으로_본다() {
        // given
        FieldCipher cipher = TestCiphers.vectorKeys();

        // when / then
        assertThat(cipher.isConfigured()).isTrue();
    }

    @Test
    void 키가_없으면_준비되지_않은_것으로_본다() {
        // given
        FieldCipher cipher = TestCiphers.withoutKeys();

        // when / then
        assertThat(cipher.isConfigured()).isFalse();
    }
}
