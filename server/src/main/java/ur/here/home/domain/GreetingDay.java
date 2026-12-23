package ur.here.home.domain;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 홈 인사의 하루(한국 날짜). 회원마다 사흘에 이틀쯤만 기억으로 인사한다.
 * 회원 ID와 날짜로 정하므로 같은 날 홈을 다시 열어도 바뀌지 않는다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class GreetingDay {

    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
    /** 셋 중 하루는 기억을 쓰지 않는다 */
    private static final int CYCLE = 3;

    /** 1970-01-01부터 센 날 수(한국 날짜) */
    private final long number;
    /** 오늘 기억으로 인사하는지 */
    private final boolean memoryDay;

    public static GreetingDay of(UUID userId, Instant now) {
        long number = LocalDate.ofInstant(now, KOREA).toEpochDay();
        long seed = seedOf(userId + ":" + number);
        return new GreetingDay(number, seed % CYCLE != 0);
    }

    /** sha256 앞 4바이트를 부호 없는 수로 읽는다 */
    private static long seedOf(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            int firstFourBytes = ByteBuffer.wrap(digest).getInt();
            return Integer.toUnsignedLong(firstFourBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
