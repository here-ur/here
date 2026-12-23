package ur.here.common.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

/**
 * AES-256-GCM 암호화. 저장값은 base64(iv 12바이트 ‖ 암호문 ‖ 태그 16바이트)로 Next(field-cipher.ts)와 같다.
 * 키는 처음 쓸 때 한 번 읽어 검사한다(키가 없어도 서버는 뜨게).
 */
@Component
@EnableConfigurationProperties(CryptoProperties.class)
class AesGcmFieldCipher implements FieldCipher {

    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int TAG_BYTES = TAG_BITS / 8;
    private static final int KEY_BYTES = 32;
    /** DB의 key_version 열이 smallint */
    private static final int MAX_KEY_VERSION = 32_767;
    private static final Pattern BASE64 = Pattern.compile("^[A-Za-z0-9+/]*={0,2}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final CryptoProperties properties;
    private volatile Keys keys;

    AesGcmFieldCipher(CryptoProperties properties) {
        this.properties = properties;
    }

    /** 지금 키로 암호화한다(매번 새 무작위 IV) */
    @Override
    public EncryptedField encrypt(String plain, String aad) {
        byte[] iv = new byte[IV_BYTES];
        RANDOM.nextBytes(iv);
        return encrypt(plain, aad, iv);
    }

    /** IV를 정해서 암호화한다(고정 테스트 벡터 확인용) */
    EncryptedField encrypt(String plain, String aad, byte[] iv) {
        Keys loadedKeys = keys();
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            SecretKeySpec key = new SecretKeySpec(loadedKeys.currentKey(), "AES");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
            // Java는 암호문 뒤에 태그를 붙여 준다 → 앞에 IV만 붙이면 Next와 같은 형식
            byte[] bodyAndTag = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] stored = ByteBuffer.allocate(IV_BYTES + bodyAndTag.length).put(iv).put(bodyAndTag).array();
            String value = Base64.getEncoder().encodeToString(stored);
            return EncryptedField.of(value, loadedKeys.currentVersion());
        } catch (GeneralSecurityException e) {
            throw new BusinessException(ErrorCode.DATA_PROTECTION_UNAVAILABLE, e);
        }
    }

    /** 키 버전에 맞는 키로 복호화한다. 키가 다르거나, 다른 aad이거나, 값이 바뀌었으면 실패한다 */
    @Override
    public String decrypt(String value, int keyVersion, String aad) {
        if (keyVersion == 0) {
            return value; // 암호화 전 평문 행
        }
        Keys loadedKeys = keys();
        byte[] key = loadedKeys.keyOf(keyVersion);
        if (key == null) {
            throw new BusinessException(ErrorCode.DATA_PROTECTION_UNAVAILABLE);
        }
        if (!BASE64.matcher(value).matches()) {
            throw new BusinessException(ErrorCode.DATA_DECRYPT_FAILED);
        }
        byte[] raw = Base64.getDecoder().decode(value);
        if (raw.length < IV_BYTES + TAG_BYTES) {
            throw new BusinessException(ErrorCode.DATA_DECRYPT_FAILED);
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            byte[] iv = Arrays.copyOfRange(raw, 0, IV_BYTES);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
            byte[] plain = cipher.doFinal(raw, IV_BYTES, raw.length - IV_BYTES);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new BusinessException(ErrorCode.DATA_DECRYPT_FAILED, e);
        }
    }

    /** 원문의 HMAC-SHA256(소문자 hex) */
    @Override
    public String contentHash(String plain) {
        Keys loadedKeys = keys();
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(loadedKeys.hmacKey(), "HmacSHA256"));
            byte[] digest = mac.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException e) {
            throw new BusinessException(ErrorCode.DATA_PROTECTION_UNAVAILABLE, e);
        }
    }

    /** 키가 제대로 들어 있는지(처음 쓸 때와 같은 검사) */
    @Override
    public boolean isConfigured() {
        try {
            keys();
            return true;
        } catch (BusinessException e) {
            return false;
        }
    }

    /** 키를 처음 쓸 때 한 번 읽고 검사한다. 잘못됐으면 평문으로 넘어가지 않고 실패한다 */
    private Keys keys() {
        Keys loadedKeys = keys;
        if (loadedKeys == null) {
            loadedKeys = Keys.from(properties);
            keys = loadedKeys;
        }
        return loadedKeys;
    }

    /** 검사를 마친 키 묶음 */
    private static final class Keys {

        private final int currentVersion;
        private final Map<Integer, byte[]> byVersion;
        private final byte[] hmacKey;

        private Keys(int currentVersion, Map<Integer, byte[]> byVersion, byte[] hmacKey) {
            this.currentVersion = currentVersion;
            this.byVersion = byVersion;
            this.hmacKey = hmacKey;
        }

        /** 설정에서 키를 읽는다. 지금 버전의 키나 HMAC 키가 없거나 형식이 틀리면 실패한다 */
        static Keys from(CryptoProperties properties) {
            Integer currentVersion = properties.getCurrentKeyVersion();
            if (currentVersion == null || currentVersion < 1 || currentVersion > MAX_KEY_VERSION) {
                throw new BusinessException(ErrorCode.DATA_PROTECTION_UNAVAILABLE);
            }
            Map<Integer, byte[]> byVersion = new HashMap<>();
            properties.getKeys().forEach((version, value) -> byVersion.put(version, decodeKey(value)));
            if (!byVersion.containsKey(currentVersion)) {
                throw new BusinessException(ErrorCode.DATA_PROTECTION_UNAVAILABLE);
            }
            byte[] hmacKey = decodeKey(properties.getHmacKey());
            return new Keys(currentVersion, Map.copyOf(byVersion), hmacKey);
        }

        /** base64 32바이트 키. 비밀값 파일 끝의 줄바꿈은 지운다 */
        private static byte[] decodeKey(String value) {
            String trimmed = value == null ? "" : value.trim();
            boolean valid = !trimmed.isEmpty() && BASE64.matcher(trimmed).matches();
            byte[] key = valid ? Base64.getDecoder().decode(trimmed) : new byte[0];
            if (key.length != KEY_BYTES) {
                throw new BusinessException(ErrorCode.DATA_PROTECTION_UNAVAILABLE);
            }
            return key;
        }

        int currentVersion() {
            return currentVersion;
        }

        byte[] currentKey() {
            return byVersion.get(currentVersion);
        }

        byte[] keyOf(int version) {
            return byVersion.get(version);
        }

        byte[] hmacKey() {
            return hmacKey;
        }
    }
}
