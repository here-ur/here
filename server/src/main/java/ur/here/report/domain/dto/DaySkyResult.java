package ur.here.report.domain.dto;

import java.time.LocalDate;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.report.domain.enums.Sky;

/**
 * 하루의 하늘. 고르기 애매한 날과 위기 표현이 있던 날은 하늘이 비어 있다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class DaySkyResult {

    private final LocalDate date;
    /** 고르지 못했으면 null */
    private final Sky sky;
    /** 위기 표현이 있던 날(앱이 하늘 대신 109를 보여 준다) */
    private final boolean crisis;

    public static DaySkyResult crisis(LocalDate date) {
        return new DaySkyResult(date, null, true);
    }

    /** 고르기 애매한 날은 sky가 비어 있다 */
    public static DaySkyResult of(LocalDate date, Optional<Sky> sky) {
        return new DaySkyResult(date, sky.orElse(null), false);
    }

    public Optional<Sky> getSky() {
        return Optional.ofNullable(sky);
    }
}
