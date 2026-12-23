package ur.here.memory.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * 선호를 알아내는 파서들이 함께 쓰는 문장 나누기와 표현. 정규식은 Next(learned-preferences.ts)와 같다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class PreferenceWords {

    /** 듣기를 가리키는 행동("먼저 내 얘기를 들어") */
    static final Pattern LISTEN = Pattern.compile(
            "(?:우선|먼저|그냥|일단|끝까지|가만히|차분히|조용히|(?:내|제)?(?:얘기|얘길|이야기|말|고민)(?:부터|를|을|만|에)?)*(?:들어|귀기울여)");
    /** 추천·제안을 가리키는 행동("네가 먼저 추천해") */
    static final Pattern SUGGESTION = Pattern.compile(
            "(?:네가|니가|너가|먼저|가끔|종종|굳이|새로운|좋은|나한테|나에게|아이디어를|뭔가를?)*"
                    + "(?:추천|제안)(?:을|이|해도|해줘도|해주면)?(?:먼저)?(?:해|받|듣)?");

    private static final int MAX_CHARS = 8000;
    /** 알아들을 수 있는 선호는 모두 이보다 짧다. 같은 말이 수천 번 이어지면 Java 정규식은 스택이 넘친다 */
    private static final int MAX_SENTENCE_CHARS = 500;
    /** JavaScript의 \s와 같은 글자. Java의 \s는 전각 공백 등을 빼놓는다 */
    private static final String SPACE = "\\s\\u000b\\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000\\ufeff";
    private static final Pattern SPACES = Pattern.compile("[" + SPACE + "]+");
    private static final Pattern SPACES_AND_MARKS = Pattern.compile("[" + SPACE + ",.!，。！~…]+");
    private static final Pattern QUESTION = Pattern.compile("[?？]");
    private static final Pattern QUOTE = Pattern.compile("[\"'“”‘’「」『』`]");
    /** 남의 말이나 연습·예시를 옮긴 말 */
    private static final Pattern REPORTED = Pattern.compile(
            ("(?:라고|라는 *말(?:을)?) *(?:친구|상대|엄마|아빠|동생|그 *사람)"
                    + "|(?:친구|상대|엄마|아빠|동생)가 *(?:말한|한) *(?:말|대사)"
                    + "|(?:이렇게|이런(?: *식으로)?) *말(?:했|하더|했대)|대사 *연습|예시(?:야|예요|입니다)")
                    .replace(" ", "[" + SPACE + "]"));
    private static final Pattern SENTENCE = Pattern.compile("[^.!?。！？\\n]+[.!?。！？]*");

    /** 문장으로 나눈다. 너무 길거나, 따옴표가 있거나, 남의 말을 옮긴 글이면 비어 있다 */
    static List<String> sentencesOf(String userText) {
        boolean tooLong = userText.length() > MAX_CHARS;
        if (tooLong || QUOTE.matcher(userText).find() || REPORTED.matcher(userText).find()) {
            return List.of();
        }
        List<String> sentences = new ArrayList<>();
        Matcher sentence = SENTENCE.matcher(userText);
        while (sentence.find()) {
            boolean readable = sentence.end() - sentence.start() <= MAX_SENTENCE_CHARS;
            if (readable) {
                sentences.add(sentence.group());
            }
        }
        return sentences;
    }

    static boolean isQuestion(String sentence) {
        return QUESTION.matcher(sentence).find();
    }

    static String withoutSpaces(String text) {
        return SPACES.matcher(text).replaceAll("");
    }

    /** 띄어쓰기와 문장 부호를 뺀다. 파서의 정규식은 모두 이 결과를 본다 */
    static String withoutSpacesAndMarks(String text) {
        return SPACES_AND_MARKS.matcher(text).replaceAll("");
    }

    /** 전체가 이 표현인지 */
    static boolean matches(Pattern pattern, String text) {
        return pattern.matcher(text).matches();
    }

    /** 이 표현이 들어 있는지 */
    static boolean contains(Pattern pattern, String text) {
        return pattern.matcher(text).find();
    }

    /** 맨 앞의 이 표현을 뗀다. 없으면 그대로다 */
    static String withoutPrefix(Pattern pattern, String text) {
        Matcher prefix = pattern.matcher(text);
        if (prefix.lookingAt()) {
            return text.substring(prefix.end());
        }
        return text;
    }
}
