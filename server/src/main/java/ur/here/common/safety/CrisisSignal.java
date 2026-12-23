package ur.here.common.safety;

import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * 위기 표현(자살·자해 등) 찾기. AI 판단과 별개로 서버가 먼저 거른다(Next의 crisis.ts와 같은 목록).
 * 키워드만 보므로 돌려 말하는 표현은 놓친다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CrisisSignal {

    /** 자바스크립트처럼 유니코드 띄어쓰기도 띄어쓰기로 본다 */
    private static final int FLAGS = Pattern.UNICODE_CHARACTER_CLASS;

    private static final Pattern MEMBER_WORDS = Pattern.compile(
            "자살|자해|죽고\\s*싶|죽어\\s*버리|죽을\\s*래|살기\\s*싫|살고\\s*싶지\\s*않|사라지고\\s*싶|"
            + "없어지고\\s*싶|극단적\\s*(인\\s*)?선택|목숨을?\\s*끊|뛰어\\s*내리|손목을?\\s*긋|유서", FLAGS);
    private static final Pattern ASSISTANT_GUIDE = Pattern.compile("109|자살\\s*예방", FLAGS);

    /** 회원이 한 말에 위기 표현이 있는지 */
    public static boolean isIn(String text) {
        return MEMBER_WORDS.matcher(text).find();
    }

    /** AI 답변이 109를 안내했는지. 회원의 말이 키워드에 걸리지 않아도 위기 대화로 본다 */
    public static boolean isGuidedIn(String assistantText) {
        return ASSISTANT_GUIDE.matcher(assistantText).find();
    }
}
