package ur.here.report.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

/**
 * 하루 활동 숫자(activity_days.stats, jsonb). 앱에 돌려주는 모양도 같다.
 * 자주 한 말(words)이 들어 있어 로그에 찍히지 않게 toString을 만들지 않는다.
 */
@Getter
@EqualsAndHashCode
@JsonIgnoreProperties(ignoreUnknown = true)
public final class DayStats {

    public static final int HOURS_PER_DAY = 24;
    private static final int MAX_COUNT = 1_000_000;
    private static final int MAX_WORD_LENGTH = 20;
    private static final int MAX_WORDS_LENGTH = 2_000;

    private final LocalDate date;
    /** 내가 한 말 수 */
    private final int said;
    /** 답을 받은 수 */
    private final int replies;
    /** 시간대별(0~23시) 내가 한 말 수 */
    private final List<Integer> hours;
    /** 자주 한 말과 횟수 */
    private final Map<String, Integer> words;
    /** 위기 표현이 있던 날인지 */
    private final boolean crisis;

    /** DB의 JSON을 읽을 때 쓴다. 새로 만들 때는 of를 쓴다 */
    @JsonCreator
    private DayStats(
            @JsonProperty("date") LocalDate date,
            @JsonProperty("said") int said,
            @JsonProperty("replies") int replies,
            @JsonProperty("hours") List<Integer> hours,
            @JsonProperty("words") Map<String, Integer> words,
            @JsonProperty("crisis") boolean crisis) {
        this.date = date;
        this.said = said;
        this.replies = replies;
        this.hours = hours;
        this.words = words;
        this.crisis = crisis;
    }

    /** 위기 표현이 있던 날은 자주 한 말을 남기지 않는다 */
    public static DayStats of(LocalDate date, int said, int replies, List<Integer> hours, Map<String, Integer> words,
            boolean crisis) {
        boolean countsAllowed = isCount(said) && isCount(replies) && hours.size() == HOURS_PER_DAY
                && hours.stream().allMatch(DayStats::isCount);
        if (!countsAllowed || !areWordsAllowed(words)) {
            throw new BusinessException(ErrorCode.INVALID_ACTIVITY);
        }
        Map<String, Integer> keptWords = crisis ? Map.of() : words;
        return new DayStats(date, said, replies, hours, keptWords, crisis);
    }

    private static boolean isCount(int value) {
        return value >= 0 && value <= MAX_COUNT;
    }

    private static boolean areWordsAllowed(Map<String, Integer> words) {
        int totalLength = 0;
        for (Map.Entry<String, Integer> word : words.entrySet()) {
            int wordLength = word.getKey().length();
            totalLength += wordLength;
            if (wordLength > MAX_WORD_LENGTH || !isCount(word.getValue())) {
                return false;
            }
        }
        return totalLength <= MAX_WORDS_LENGTH;
    }

    /**
     * 저장된 숫자와 새로 받은 숫자를 합친다. 원문은 30일 뒤 지워져 다시 세면 줄어들 수 있으므로 말 수가 많은 쪽을 남긴다.
     * 위기 표시는 한 번 생기면 지우지 않는다.
     */
    DayStats mergeWith(DayStats received) {
        boolean savedIsLarger = said + replies > received.said + received.replies;
        DayStats larger = savedIsLarger ? this : received;
        boolean anyCrisis = crisis || received.crisis;
        return of(date, larger.said, larger.replies, larger.hours, larger.words, anyCrisis);
    }
}
