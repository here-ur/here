package ur.here.report.controller.response;

import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.report.domain.dto.DaySkyResult;
import ur.here.report.domain.enums.Sky;

/**
 * 날마다 고른 하늘 응답.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ReportSkyResponse {

    private final List<Day> days;

    public static ReportSkyResponse from(List<DaySkyResult> daySkyList) {
        List<Day> days = new ArrayList<>();
        for (DaySkyResult daySky : daySkyList) {
            String sky = daySky.getSky().map(Sky::value).orElse(null);
            Day day = new Day(daySky.getDate().toString(), sky, daySky.isCrisis());
            days.add(day);
        }
        return new ReportSkyResponse(List.copyOf(days));
    }

    @Getter
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Day {

        private final String date;
        /** 고르지 못했으면 null로 보낸다 */
        private final String sky;
        private final boolean crisis;
    }
}
