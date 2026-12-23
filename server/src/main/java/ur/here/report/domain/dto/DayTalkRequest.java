package ur.here.report.domain.dto;

import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 하늘을 고를 하루: 날짜와 그날 회원이 한 말. 대화 내용이라 로그에 찍히지 않게 toString을 만들지 않는다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class DayTalkRequest {

    private final LocalDate date;
    private final String text;

    public static DayTalkRequest of(LocalDate date, String text) {
        return new DayTalkRequest(date, text);
    }
}
