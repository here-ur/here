package ur.here.chat.domain.context;

import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * 인사와 "뭐 해?" 같은 가벼운 첫마디 찾기. 이런 말에는 지난 이야기를 꺼내지 않고 가볍게 받는다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CasualOpening {

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS;

    private static final Pattern GREETING = Pattern.compile(
            "(?:ㅎ\\s*ㅇ|안녕(?:하세요|하세용|하십니까)?|안뇽|하이|헬로|hi|hello|hey)[\\s!?.~ㅋㅎㅠㅜ👋🙂😊]*", FLAGS);
    // 앞말 반복은 *+로 되돌아가지 않게 한다. 같은 말이 수천 번 이어져도 스택이 넘치지 않는다
    private static final Pattern WHAT_ARE_YOU_DOING = Pattern.compile(
            "(?:(?:야|너|넌|지금|오늘|Here|히어|근데)\\s*)*+(?:뭐|모|머)\\s*"
                    + "(?:해|해요|하냐|하니|하고\\s*있(?:어|어요|니|냐)|하는\\s*중(?:이야)?)[\\s!?.~ㅋㅎㅠㅜ]*", FLAGS);

    /** 인사만 한 말인지 */
    public static boolean isGreeting(String text) {
        return GREETING.matcher(text.strip()).matches();
    }

    /** 인사이거나 "뭐 해?" 같은 안부인지 */
    public static boolean isIn(String text) {
        return isGreeting(text) || WHAT_ARE_YOU_DOING.matcher(text.strip()).matches();
    }
}
