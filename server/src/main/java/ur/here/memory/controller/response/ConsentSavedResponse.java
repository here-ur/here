package ur.here.memory.controller.response;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;

/**
 * 동의를 저장했다는 응답({"ok": true}). 앱이 ok가 true인지 확인한다.
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ConsentSavedResponse {

    private final boolean ok;

    public static ConsentSavedResponse create() {
        return new ConsentSavedResponse(true);
    }
}
