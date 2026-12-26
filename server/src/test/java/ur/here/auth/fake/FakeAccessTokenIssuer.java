package ur.here.auth.fake;

import java.util.UUID;
import ur.here.auth.service.port.AccessTokenIssuer;

/** 서명하지 않고 회원 ID를 알아볼 수 있는 글자를 준다 */
public final class FakeAccessTokenIssuer implements AccessTokenIssuer {

    @Override
    public String issue(UUID userId, UUID sessionId) {
        return "access-" + userId;
    }
}
