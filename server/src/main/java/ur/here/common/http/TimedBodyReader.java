package ur.here.common.http;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 외부 API 응답 본문을 제한 시간 안에서만 읽는다.
 * HttpRequest.timeout은 응답 헤더를 받으면 끝나서, 본문이 도중에 멈추면 끝없이 기다리게 된다.
 */
public final class TimedBodyReader {

    private TimedBodyReader() {
    }

    /** maxBytes까지만 읽고 스트림을 닫는다. 늦으면 읽기를 취소하고 HttpTimeoutException */
    public static byte[] read(InputStream body, int maxBytes, Duration timeout) throws IOException, InterruptedException {
        FutureTask<byte[]> readTask = new FutureTask<>(() -> {
            try (body) {
                return body.readNBytes(maxBytes);
            }
        });
        Thread.ofVirtual().name("http-body-reader").start(readTask);
        try {
            long timeoutNanos = Math.max(0, timeout.toNanos());
            return readTask.get(timeoutNanos, TimeUnit.NANOSECONDS);
        } catch (TimeoutException e) {
            // 읽던 스레드를 인터럽트하면 스트림이 닫히고 연결도 끊긴다
            readTask.cancel(true);
            throw new HttpTimeoutException("response body timed out");
        } catch (InterruptedException e) {
            readTask.cancel(true);
            throw e;
        } catch (ExecutionException e) {
            throw new IOException("response body read failed", e.getCause());
        }
    }
}
