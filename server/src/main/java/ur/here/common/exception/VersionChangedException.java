package ur.here.common.exception;

import lombok.Getter;

/**
 * 앱이 예전 버전을 보고 보낸 요청. 응답에 지금 버전(version)이 붙는다.
 */
@Getter
public class VersionChangedException extends BusinessException {

    private final String currentVersion;

    public VersionChangedException(ErrorCode errorCode, String currentVersion) {
        super(errorCode);
        this.currentVersion = currentVersion;
    }
}
