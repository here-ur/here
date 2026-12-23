package ur.here.report.domain.enums;

import java.util.Optional;

/**
 * 하루 이야기의 결을 나타내는 하늘. 앱은 소문자 값으로 주고받는다.
 */
public enum Sky {

    SUNNY,
    COZY,
    CLOUDY,
    RAIN,
    THUNDER,
    WIND;

    public String value() {
        return name().toLowerCase();
    }

    /** 소문자 값으로 찾는다. 없는 값이면 비어 있다 */
    public static Optional<Sky> find(String value) {
        for (Sky sky : values()) {
            if (sky.value().equals(value)) {
                return Optional.of(sky);
            }
        }
        return Optional.empty();
    }
}
