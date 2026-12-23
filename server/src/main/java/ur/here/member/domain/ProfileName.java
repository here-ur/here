package ur.here.member.domain;

import java.text.Normalizer;
import java.util.regex.Pattern;

/**
 * 회원이 정한 이름을 지시문에 넣어도 되는 글자만 남긴다. 앱(src/lib/onboarding.ts)과 같은 규칙이다.
 */
public final class ProfileName {

    private static final String DEFAULT_COMPANION = "호야";
    private static final int MAX_COMPANION_CHARS = 10;
    private static final int MAX_NICKNAME_LETTERS = 12;
    private static final Pattern SPACES = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern NOT_COMPANION_LETTER = Pattern.compile("[^가-힣a-zA-Z0-9 ]");
    // 화면에 보이지 않는 글자(유니코드 Default_Ignorable_Code_Point)
    private static final Pattern INVISIBLE = Pattern.compile("[\\x{AD}\\x{34F}\\x{61C}\\x{115F}-\\x{1160}"
            + "\\x{17B4}-\\x{17B5}\\x{180B}-\\x{180F}\\x{200B}-\\x{200F}\\x{202A}-\\x{202E}\\x{2060}-\\x{206F}\\x{3164}"
            + "\\x{FE00}-\\x{FE0F}\\x{FEFF}\\x{FFA0}\\x{FFF0}-\\x{FFF8}\\x{1BCA0}-\\x{1BCA3}\\x{1D173}-\\x{1D17A}"
            + "\\x{E0000}-\\x{E0FFF}]");
    private static final Pattern NOT_NICKNAME_LETTER = Pattern.compile("[^\\p{L}\\p{M}\\p{N}\\s]|\\p{Me}",
            Pattern.UNICODE_CHARACTER_CLASS);
    // 붙을 글자가 없는 결합 부호
    private static final Pattern LOOSE_MARK = Pattern.compile("(?<![\\p{L}\\p{M}])\\p{M}+");

    private ProfileName() {
    }

    /** 캐릭터 이름. 쓸 글자가 없으면 기본 이름 */
    public static String cleanCompanion(String name) {
        if (name == null) {
            return DEFAULT_COMPANION;
        }
        String oneSpaced = SPACES.matcher(name).replaceAll(" ");
        String letters = NOT_COMPANION_LETTER.matcher(oneSpaced).replaceAll("").strip();
        String shortened = letters.substring(0, Math.min(letters.length(), MAX_COMPANION_CHARS));
        return shortened.isEmpty() ? DEFAULT_COMPANION : shortened;
    }

    /** 회원이 불러 달라고 한 이름. 쓸 글자가 없으면 빈 글자 */
    public static String cleanNickname(String name) {
        if (name == null) {
            return "";
        }
        String composed = Normalizer.normalize(name, Normalizer.Form.NFC);
        String visible = INVISIBLE.matcher(composed).replaceAll("");
        String letters = NOT_NICKNAME_LETTER.matcher(visible).replaceAll("");
        String attached = LOOSE_MARK.matcher(letters).replaceAll("");
        String oneSpaced = SPACES.matcher(attached).replaceAll(" ").strip();
        int letterCount = oneSpaced.codePointCount(0, oneSpaced.length());
        int end = oneSpaced.offsetByCodePoints(0, Math.min(letterCount, MAX_NICKNAME_LETTERS));
        return oneSpaced.substring(0, end).strip();
    }
}
