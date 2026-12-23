package ur.here.memory.controller.response;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;

/**
 * 대화를 저장했다는 응답({"saved": true}).
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class SavedResponse {

    private final boolean saved;

    public static SavedResponse create() {
        return new SavedResponse(true);
    }
}
