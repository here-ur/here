package ur.here.common.quota;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 회원이 지금 1분(또는 하루) 동안 요청한 횟수(api_usage_windows). 종류와 기간마다 한 줄이고, 기간이 바뀌면 1부터 다시 센다.
 * 기간은 요청한 때부터가 아니라 정해진 시각에 바뀐다(1분은 매 분 0초, 하루는 UTC 자정 = 한국 오전 9시).
 */
@Entity
@Table(name = "api_usage_windows")
@IdClass(RequestCount.Key.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
class RequestCount {

    static final int MINUTE_SECONDS = 60;
    static final int DAY_SECONDS = 86_400;

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Id
    private String resource;

    @Id
    @Column(name = "window_seconds")
    private int windowSeconds;

    /** 세고 있는 기간의 시작(1970년부터의 초) */
    @Column(name = "window_start")
    private long windowStart;

    private int used;

    private RequestCount(UUID userId, RequestKind kind, int windowSeconds) {
        this.userId = userId;
        this.resource = kind.resource();
        this.windowSeconds = windowSeconds;
    }

    /** 처음 요청하는 회원의 빈 횟수 */
    static RequestCount empty(UUID userId, RequestKind kind, int windowSeconds) {
        return new RequestCount(userId, kind, windowSeconds);
    }

    /** 지금 기간에 이미 한도만큼 요청했는지 */
    boolean isFull(int limit, Instant now) {
        boolean sameWindow = windowStart == windowStartAt(now);
        return sameWindow && used >= limit;
    }

    /** 다음 기간까지 남은 초 */
    long secondsUntilNextWindow(Instant now) {
        long nextWindowStart = windowStartAt(now) + windowSeconds;
        return nextWindowStart - now.getEpochSecond();
    }

    /** 한 번 요청했다. 기간이 바뀌었으면 1부터 다시 센다 */
    void increase(Instant now) {
        long currentWindowStart = windowStartAt(now);
        if (windowStart == currentWindowStart) {
            used = used + 1;
            return;
        }
        windowStart = currentWindowStart;
        used = 1;
    }

    private long windowStartAt(Instant now) {
        long nowSeconds = now.getEpochSecond();
        return nowSeconds - nowSeconds % windowSeconds;
    }

    @EqualsAndHashCode
    @NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
    static class Key implements Serializable {

        private UUID userId;
        private String resource;
        private int windowSeconds;
    }
}
