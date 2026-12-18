package ur.here.memory.domain.dto;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 암호화한 대화 원문 한 건: 암호문, 키 버전, 원문 해시(재전송 중복 확인용).
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class EncryptedContent {

    private final String content;
    private final int keyVersion;
    private final String hash;

    public static EncryptedContent of(String content, int keyVersion, String hash) {
        return new EncryptedContent(content, keyVersion, hash);
    }
}
