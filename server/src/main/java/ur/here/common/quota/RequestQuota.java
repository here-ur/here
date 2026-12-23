package ur.here.common.quota;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

/**
 * 회원별 요청 횟수 한도. 유료 기능을 부르기 전에 확인한다.
 */
@Component
@RequiredArgsConstructor
public class RequestQuota {

    private final RequestCounter requestCounter;

    /** 한 번 쓴다. 한도를 넘었으면 429, 확인하지 못하면 503으로 막는다(세지 못한 채 유료 기능을 부르지 않게) */
    public void use(UUID userId, RequestKind kind) {
        try {
            requestCounter.count(userId, kind);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.REQUEST_LIMIT_UNAVAILABLE);
        }
    }
}
