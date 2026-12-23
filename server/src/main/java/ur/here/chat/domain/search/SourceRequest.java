package ur.here.chat.domain.search;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * 회원이 답과 함께 출처를 달라고 했는지. 달라고 했을 때만 검색 출처를 답에 붙인다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class SourceRequest {

    /** "출처 없이", "링크는 빼고" */
    private static final Pattern REFUSED = Pattern.compile(
            "(?:출처|링크|url|자료|원문).{0,14}(?:없이|필요\\s*없|말고|빼|제외|생략|하지\\s*마|주지\\s*마|안\\s*(?:줘|알려|보여|해))"
                    + "|(?:no|without|don't include)\\s+(?:sources?|links?|citations?|urls?)");
    /** "어디서 봤어?", "근거가 뭐야" */
    private static final Pattern ASKED_WHERE = Pattern.compile(
            "어디(?:서|에서)\\s*(?:봤|본|찾|읽|확인|가져|나온|볼|알았)|(?:근거|정보원)(?:가|는)?\\s*(?:뭐|어디|\\?)");
    private static final Pattern ASKED_IN_ENGLISH = Pattern.compile(
            "\\b(?:sources?|citations?|references?|links?)\\s*\\??$"
                    + "|(?:show|send|share|give|provide|include)\\b.*\\b(?:links?|sources?|citations?|urls?)\\b");
    /** 출처를 가리키는 말. 아래 두 패턴으로 이 말 뒤에 이어지는 말을 본다 */
    private static final Pattern SOURCE_WORD = Pattern.compile(
            "출처|링크(?!드인)|\\burls?\\b|공식\\s*주소|참고\\s*자료|공식\\s*(?:문서|사이트|홈페이지)|근거\\s*자료|원문");
    /** "공식 문서를 기준으로 알려줘": 출처를 달라는 말이 아니라 찾는 방법 */
    private static final Pattern USED_AS_BASIS = Pattern.compile(
            "^(?:를|을|에|에서|로)?\\s*(?:기준|보고|참고|바탕|찾아서|확인해서|따르면|있는 내용)");
    /** "출처는?" */
    private static final Pattern NOTHING_FOLLOWS = Pattern.compile("[은는도만요\\s?!.~]*");
    private static final Pattern ASKED_TO_GIVE = Pattern.compile(
            "알려|보여|보내|공유|줘|줄래|주세요|달라|어디|뭐|뭔|있어|제시|붙여|남겨|첨부|포함|밝혀");

    /** 전각 공백 같은 특수한 빈칸 */
    private static final Pattern WIDE_SPACE = Pattern.compile("[\\s&&[^\\r\\n]]", Pattern.UNICODE_CHARACTER_CLASS);

    public static boolean isIn(String message) {
        String oneKindSpaced = WIDE_SPACE.matcher(message).replaceAll(" ");
        String text = oneKindSpaced.strip().toLowerCase(Locale.ROOT);
        if (REFUSED.matcher(text).find()) {
            return false;
        }
        if (ASKED_WHERE.matcher(text).find() || ASKED_IN_ENGLISH.matcher(text).find()) {
            return true;
        }
        Matcher sourceWord = SOURCE_WORD.matcher(text);
        if (!sourceWord.find()) {
            return false;
        }
        String following = text.substring(sourceWord.end());
        if (USED_AS_BASIS.matcher(following).find()) {
            return false;
        }
        return NOTHING_FOLLOWS.matcher(following).matches() || ASKED_TO_GIVE.matcher(following).find();
    }
}
