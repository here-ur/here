package ur.here.home.controller.port;

import java.util.Optional;
import java.util.UUID;

/**
 * 홈에서 먼저 건네는 인사말.
 */
public interface HomeGreetingService {

    /** 내 기억에서 고른 소재로 만든 인사말. 없으면(앱은 인사말을 띄우지 않는다) 비어 있다 */
    Optional<String> findHeadline(UUID userId);
}
