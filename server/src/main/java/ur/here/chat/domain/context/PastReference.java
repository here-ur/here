package ur.here.chat.domain.context;

import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * 지난 이야기를 다시 가리키는 말 찾기. 이때만 이전 대화를 답변에 넣는다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PastReference {

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS;

    private static final Pattern PAST_TIME = Pattern.compile("어제|저번|지난번|아까|예전에|지난주|그날");
    /** "어제 사려던 우산 무슨 색이었지?"처럼 기억을 묻는 말 */
    private static final Pattern DETAIL_QUESTION = Pattern.compile(
            "(?:무슨|뭐|몇|어떤|어느|어디|누구|언제|얼마|어떻게).{0,35}"
                    + "(?:였|었|했|랬|더)(?:지|나|더라|라|던가|어|을까)(?:요)?[\\s?!.~ㅋㅎ]*$", FLAGS);
    /** "내가 뭐라고 했더라?"처럼 자기가 한 말을 확인하는 말. 남의 말을 전하는 것은 뺀다 */
    private static final Pattern OWN_WORDS_CHECK = Pattern.compile(
            "(?:^|[\\s,.!?])(?:내가|제가|나는|저는|난(?=\\s))[^.!?。？！\\n]{1,100}(?:다고|라고|자고|냐고)\\s*했(?:었)?"
                    + "(?:어(?:요)?\\s*[?？]|(?:나|던가|지|더라)(?:요)?)[\\s?？!~ㅋㅎ]*$", FLAGS);
    private static final Pattern PAST_TALK = Pattern.compile(
            "(?:어제|저번|지난번|아까|예전에|전에|지난주).{0,35}(?:얘기|말한|말했|이야기|기억|추천|골라)|지난\\s*대화"
                    + "|그때|그거|그걸|그곳|그\\s+(?:일|얘기|이야기|사람|친구)|기억(?:해|나|하지)|얘기했|말했|remember|last time", FLAGS);

    public static boolean isIn(String text) {
        boolean pastDetail = PAST_TIME.matcher(text).find() && DETAIL_QUESTION.matcher(text.strip()).find();
        return pastDetail || OWN_WORDS_CHECK.matcher(text).find() || PAST_TALK.matcher(text).find();
    }
}
