package ur.here.voice.domain;

import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * 예전 Vercel 방식이 쓰던 token_hash 열을 채우는 무작위 값. 열이 필수라 넣을 뿐 확인에는 쓰지 않는다.
 */
final class UnusedTokenHash {

    private static final int BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private UnusedTokenHash() {
    }

    static String random() {
        byte[] bytes = new byte[BYTES];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
