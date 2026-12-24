package ur.here.memory.domain.dto;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.common.exception.ErrorCode;
import ur.here.common.request.RequestBodyRule;

/**
 * 앱이 보낸 동의. 버전은 앱이 화면에 보여 준 문구의 버전이다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
@RequestBodyRule(maxBytes = 1024, invalid = ErrorCode.CONSENT_ITEMS_REQUIRED)
public class ConsentRequest {

    private String version;
    private boolean privacy;
    private boolean sensitive;

    /** 지금 문구가 아닌 다른 문구를 보고 보냈는지 */
    public boolean isForOtherVersion(String currentVersion) {
        return version != null && !currentVersion.equals(version);
    }

    /** 문구 버전과 필수 두 항목이 모두 있는지 */
    public boolean isComplete() {
        return version != null && privacy && sensitive;
    }
}
