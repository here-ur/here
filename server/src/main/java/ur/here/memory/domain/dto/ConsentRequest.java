package ur.here.memory.domain.dto;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;

/**
 * 앱이 보낸 동의. 버전은 앱이 화면에 보여 준 문구의 버전이다.
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ConsentRequest {

    /** 버전을 보냈는지. 보냈는데 글자가 아니면 version은 비어 있다 */
    private final boolean versionSent;
    private final String version;
    private final boolean privacyAccepted;
    private final boolean sensitiveAccepted;

    public static ConsentRequest of(boolean versionSent, String version, boolean privacyAccepted, boolean sensitiveAccepted) {
        return new ConsentRequest(versionSent, version, privacyAccepted, sensitiveAccepted);
    }

    /** 지금 문구가 아닌 다른 문구를 보고 보냈는지 */
    public boolean isForOtherVersion(String currentVersion) {
        return versionSent && !currentVersion.equals(version);
    }

    /** 문구 버전과 필수 두 항목이 모두 있는지 */
    public boolean isComplete() {
        return versionSent && privacyAccepted && sensitiveAccepted;
    }
}
