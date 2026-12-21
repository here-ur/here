package ur.here.common.crypto;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 암호화한 값과 그때 쓴 키 버전. 키 버전 0은 암호화하지 않은 값(예전 평문 행, 빈 요약).
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class EncryptedField {

    private final String value;
    private final int keyVersion;

    public static EncryptedField of(String value, int keyVersion) {
        return new EncryptedField(value, keyVersion);
    }
}
