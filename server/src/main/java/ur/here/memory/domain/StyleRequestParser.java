package ur.here.memory.domain;

import java.util.Optional;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import ur.here.memory.domain.dto.PreferenceChange;
import ur.here.memory.domain.enums.PreferenceKey;
import ur.here.memory.domain.enums.PreferenceValue;

/**
 * 말투·호칭·농담에 대한 직접 요청을 알아낸다.
 * 사용자의 말투나 웃음으로 짐작하지 않고, 부르지 말라고 한 이름은 남기지 않는다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class StyleRequestParser {

    private static final Pattern LEAD_IN = Pattern.compile(
            "(?:나한테(?:는)?|저한테(?:는)?|나를|저를|나|저|우리|그냥|좀|다시|이제)+");

    private static final Pattern POLITE_IS_COMFORTABLE = Pattern.compile(
            "(?:존댓말|존대)(?:이|가|로하는게)?(?:더)?편해(?:요)?");
    private static final Pattern USE_POLITE = Pattern.compile(
            "(?:존댓말|존대)(?:로|을)?(?:좀)?(?:해|말해|얘기해|써)(?:줘|주세요|줘요|주라|주면좋겠어)?");
    private static final Pattern STOP_CASUAL = Pattern.compile(
            "(?:반말(?:은|을)?(?:하지|쓰지)|말(?:을)?놓지)(?:마|마세요|말아줘|말아주세요)");

    private static final Pattern CASUAL_IS_COMFORTABLE = Pattern.compile(
            "(?:말놓자|반말하자|반말(?:이|로하는게)?(?:더)?편해(?:요)?)");
    private static final Pattern USE_CASUAL = Pattern.compile(
            "(?:반말(?:로|을)?(?:해|써|말해|얘기해)|말(?:을)?(?:편하게)?놔|편하게말해)"
                    + "(?:줘|주세요|줘요|도돼|도돼요|주라|주면좋겠어)?");
    private static final Pattern ALLOW_CASUAL = Pattern.compile("(?:말(?:을)?놓아도|말(?:을)?편하게해도)돼(?:요)?");
    private static final Pattern STOP_POLITE = Pattern.compile(
            "(?:존댓말(?:은|을)?(?:하지|쓰지)|존대하지)(?:마|마세요|말아줘|말아주세요)");

    private static final Pattern STOP_CALLING_NAME = Pattern.compile(
            "(?:(?:내|제)?(?:이름|별명|닉네임)(?:을|은|으로)?|(?:그|그런)(?:이름|별명|호칭)(?:은|으로)?|그렇게"
                    + "|(?!.*(?:친구|동생|그애|걔|엄마|아빠|[을를]))[가-힣]{1,6}라고)"
                    + "(?:좀)?(?:부르지|불러주지|쓰지)(?:마|마세요|말아줘|말아주세요)");
    private static final Pattern DISLIKE_NICKNAME = Pattern.compile(
            "(?:그|그런)(?:호칭|별명)(?:은|이)?(?:싫어|불편해|별로야)(?:요)?");
    private static final Pattern ALLOW_NAME = Pattern.compile("(?:내|제)?이름(?:을|으로)?불러도돼(?:요)?");

    private static final Pattern STOP_TEASING = Pattern.compile("놀리지(?:마|마세요|말아줘|말아주세요)");
    private static final Pattern STOP_JOKES = Pattern.compile(
            "(?:그런|그|이런|이|괜히|먼저|자꾸|같은)?(?:농담|장난|드립)(?:은|을|도)?(?:좀)?"
                    + "(?:(?:하지|치지|걸지|던지지)(?:마|마세요|말아줘|말아주세요)|싫어|불편해|별로야)(?:요)?");
    private static final Pattern ALLOW_JOKES = Pattern.compile(
            "(?:농담|장난)(?:은|을|도)?(?:다시)?(?:해도|쳐도)돼(?:요)?");

    /** 요청한 말투·호칭·농담 선호. 그런 말이 아니면 비어 있다 */
    static Optional<PreferenceChange> parse(String text) {
        String request = PreferenceWords.withoutPrefix(LEAD_IN, text);
        if (matchesAny(request, POLITE_IS_COMFORTABLE, USE_POLITE, STOP_CASUAL)) {
            return changeTo(PreferenceValue.POLITE);
        }
        if (matchesAny(request, CASUAL_IS_COMFORTABLE, USE_CASUAL, ALLOW_CASUAL, STOP_POLITE)) {
            return changeTo(PreferenceValue.CASUAL);
        }
        if (matchesAny(request, STOP_CALLING_NAME, DISLIKE_NICKNAME)) {
            return changeTo(PreferenceValue.OMIT);
        }
        if (matchesAny(request, ALLOW_NAME)) {
            return reset(PreferenceKey.ADDRESS);
        }
        if (matchesAny(request, STOP_TEASING)) {
            return changeTo(PreferenceValue.NO_TEASING);
        }
        if (matchesAny(request, STOP_JOKES)) {
            return changeTo(PreferenceValue.OFF);
        }
        if (matchesAny(request, ALLOW_JOKES)) {
            return reset(PreferenceKey.HUMOR);
        }
        return Optional.empty();
    }

    private static boolean matchesAny(String request, Pattern... patterns) {
        for (Pattern pattern : patterns) {
            if (PreferenceWords.matches(pattern, request)) {
                return true;
            }
        }
        return false;
    }

    private static Optional<PreferenceChange> changeTo(PreferenceValue preferenceValue) {
        PreferenceChange change = PreferenceChange.to(preferenceValue);
        return Optional.of(change);
    }

    private static Optional<PreferenceChange> reset(PreferenceKey preferenceKey) {
        PreferenceChange change = PreferenceChange.reset(preferenceKey);
        return Optional.of(change);
    }
}
