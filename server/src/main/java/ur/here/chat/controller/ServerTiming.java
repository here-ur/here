package ur.here.chat.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 단계마다 걸린 시간을 Server-Timing 헤더로 알린다. 브라우저 개발자 도구에서 본다 */
final class ServerTiming {

    static final String HEADER = "Server-Timing";
    private static final double NANOS_PER_MILLI = 1_000_000;

    private final List<String> entries = new ArrayList<>();
    private long lastMarkNanos = System.nanoTime();

    private ServerTiming() {
    }

    static ServerTiming start() {
        return new ServerTiming();
    }

    /** 직전 단계가 끝난 뒤부터 지금까지를 이 이름으로 남긴다 */
    void mark(String stepName) {
        long nowNanos = System.nanoTime();
        double elapsedMillis = (nowNanos - lastMarkNanos) / NANOS_PER_MILLI;
        entries.add(String.format(Locale.ROOT, "%s;dur=%.1f", stepName, elapsedMillis));
        lastMarkNanos = nowNanos;
    }

    String toHeaderValue() {
        return String.join(", ", entries);
    }
}
