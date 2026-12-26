package ur.here.auth.controller.port;

import java.util.Optional;
import java.util.UUID;
import ur.here.auth.domain.RefreshTokenSecret;
import ur.here.auth.domain.dto.LoginTokensResult;

/**
 * 로그인 유지: 세션 시작, 토큰 갱신, 로그아웃, 끝난 세션 정리.
 */
public interface LoginSessionService {

    /** 로그인에 성공한 계정의 세션을 새로 만든다 */
    LoginTokensResult start(UUID userId);

    /** 토큰을 새것으로 바꾼다. 다시 로그인해야 하면 비어 있다 */
    Optional<LoginTokensResult> refresh(RefreshTokenSecret refreshToken);

    /** 이 기기의 세션만 끊는다. 이미 끊겼거나 모르는 토큰이면 아무 일도 하지 않는다 */
    void logout(RefreshTokenSecret refreshToken);

    /** 이 회원의 모든 기기를 로그아웃한다(탈퇴) */
    void logoutAllDevices(UUID userId);

    /** 만료됐거나 끊긴 세션과, 다시 올 일이 없는 오래된 토큰을 지운다. 지운 세션 수를 돌려준다 */
    int deleteEndedSessions();
}
