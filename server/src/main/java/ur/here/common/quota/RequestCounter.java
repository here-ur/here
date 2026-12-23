package ur.here.common.quota;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ur.here.common.exception.ErrorCode;
import ur.here.common.exception.RetryLaterException;

/**
 * 한도를 확인하고 횟수를 올리는 트랜잭션.
 */
@Component
@RequiredArgsConstructor
class RequestCounter {

    private static final int TIMEOUT_SECONDS = 3;

    private final RequestLimitJpaRepository requestLimitJpaRepository;
    private final RequestCountJpaRepository requestCountJpaRepository;
    private final Clock clock;

    /** 1분·하루 한도 중 하나라도 찼으면 세지 않고, 더 오래 기다려야 하는 쪽의 남은 초를 알린다 */
    @Transactional(timeout = TIMEOUT_SECONDS)
    public void count(UUID userId, RequestKind kind) {
        requestCountJpaRepository.lockMember(userId);
        Instant now = clock.instant();
        String resource = kind.resource();
        RequestLimit limit = requestLimitJpaRepository.findById(resource).orElseThrow();
        List<RequestCount> requestCounts = requestCountJpaRepository.findByUserIdAndResource(userId, resource);
        RequestCount minuteCount = pick(requestCounts, userId, kind, RequestCount.MINUTE_SECONDS);
        RequestCount dayCount = pick(requestCounts, userId, kind, RequestCount.DAY_SECONDS);

        if (limit.hasDailyLimit() && dayCount.isFull(limit.getPerDay(), now)) {
            throw new RetryLaterException(ErrorCode.REQUEST_LIMIT_EXCEEDED, dayCount.secondsUntilNextWindow(now));
        }
        if (minuteCount.isFull(limit.getPerMinute(), now)) {
            throw new RetryLaterException(ErrorCode.REQUEST_LIMIT_EXCEEDED, minuteCount.secondsUntilNextWindow(now));
        }

        minuteCount.increase(now);
        requestCountJpaRepository.save(minuteCount);
        if (limit.hasDailyLimit()) {
            dayCount.increase(now);
            requestCountJpaRepository.save(dayCount);
        }
    }

    private static RequestCount pick(List<RequestCount> requestCounts, UUID userId, RequestKind kind, int windowSeconds) {
        for (RequestCount requestCount : requestCounts) {
            if (requestCount.getWindowSeconds() == windowSeconds) {
                return requestCount;
            }
        }
        return RequestCount.empty(userId, kind, windowSeconds);
    }
}
