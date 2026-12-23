package ur.here.report.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import ur.here.common.safety.CrisisSignal;
import ur.here.memory.domain.dto.HistoryMessageResult;
import ur.here.memory.domain.enums.MessageRole;

/**
 * 대화 원문을 날짜별 숫자로 센다(한국 시간 기준). AI에 보내지 않는다. 규칙은 Next의 summarizeDays와 같다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class DayStatsCounter {

    /** 날짜순. 내가 한 말이 없는 날은 뺀다. excludedNames는 자주 한 말에서 뺄 이름(내 이름, 캐릭터 이름) */
    public static List<DayStats> count(List<HistoryMessageResult> messages, List<String> excludedNames) {
        Map<LocalDate, Day> days = new TreeMap<>();
        for (HistoryMessageResult message : messages) {
            LocalDate date = ActivityDay.today(message.getCreatedAt());
            Day day = days.computeIfAbsent(date, newDate -> new Day());
            day.add(message);
        }
        List<DayStats> dayStatsList = new ArrayList<>();
        for (Map.Entry<LocalDate, Day> entry : days.entrySet()) {
            Day day = entry.getValue();
            if (!day.memberTexts.isEmpty()) {
                DayStats dayStats = day.toDayStats(entry.getKey(), excludedNames);
                dayStatsList.add(dayStats);
            }
        }
        return dayStatsList;
    }

    /** 세는 중인 하루 */
    private static final class Day {

        private final List<String> memberTexts = new ArrayList<>();
        private final List<Integer> hours = new ArrayList<>(Collections.nCopies(DayStats.HOURS_PER_DAY, 0));
        private int replies;
        private boolean crisis;

        private void add(HistoryMessageResult message) {
            String content = message.getContent();
            if (message.getRole() != MessageRole.USER) {
                replies++;
                crisis = crisis || CrisisSignal.isGuidedIn(content);
                return;
            }
            memberTexts.add(content);
            crisis = crisis || CrisisSignal.isIn(content);
            int hour = hourOf(message.getCreatedAt());
            hours.set(hour, hours.get(hour) + 1);
        }

        private static int hourOf(Instant createdAt) {
            return createdAt.atZone(ActivityDay.KOREA).getHour();
        }

        private DayStats toDayStats(LocalDate date, List<String> excludedNames) {
            // 위기 표현이 있던 날은 자주 한 말을 세지 않는다
            Map<String, Integer> words = crisis ? Map.of() : WordCounter.count(memberTexts, excludedNames);
            return DayStats.of(date, memberTexts.size(), replies, hours, words, crisis);
        }
    }
}
