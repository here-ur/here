package ur.here.memory.domain.dto;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;

/**
 * 기억 동의를 (다시) 받아야 하는지와 지금 동의 버전.
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ConsentStatusResult {

    private final boolean required;
    /** 기억 기능이 꺼져 있으면 null */
    private final String version;

    public static ConsentStatusResult of(boolean required, String version) {
        return new ConsentStatusResult(required, version);
    }

    /** 기억 기능이 꺼져 있어 동의를 묻지 않는다 */
    public static ConsentStatusResult notNeeded() {
        return new ConsentStatusResult(false, null);
    }
}
