package ur.here.common.ai;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 제목(##)으로 나눈 지시문 파일. 상황에 맞는 문단만 골라 쓴다.
 * 제목이나 플레이스홀더({{이름}})가 코드와 다르면 서버가 뜨지 않게 실패한다.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class PromptSections {

    private static final Pattern HEADING = Pattern.compile("^## +", Pattern.MULTILINE | Pattern.UNIX_LINES);
    private static final Pattern VARIABLE = Pattern.compile("\\{\\{(\\w+)}}");

    private final Map<String, String> textsByHeading;

    /** variables: 제목별로 그 문단에 있어야 하는 플레이스홀더. 없는 문단은 적지 않는다 */
    public static PromptSections load(String resourcePath, List<String> headings, Map<String, Set<String>> variables) {
        String text = PromptText.loadAsWritten(resourcePath);
        return parse(resourcePath, text, headings, variables);
    }

    static PromptSections parse(String name, String text, List<String> headings, Map<String, Set<String>> variables) {
        String[] parts = HEADING.split(text, -1);
        if (!parts[0].isBlank()) {
            throw invalid(name, "첫 제목 앞에 글이 있음");
        }
        Map<String, String> textsByHeading = new LinkedHashMap<>();
        for (int i = 1; i < parts.length; i++) {
            String[] headingAndText = parts[i].split("\n", 2);
            String heading = headingAndText[0].strip();
            String sectionText = headingAndText.length == 2 ? headingAndText[1].strip() : "";
            if (!headings.contains(heading) || textsByHeading.containsKey(heading)) {
                throw invalid(name, "모르거나 겹친 제목: " + heading);
            }
            requireVariables(name, heading, sectionText, variables.getOrDefault(heading, Set.of()));
            textsByHeading.put(heading, sectionText);
        }
        if (textsByHeading.size() != headings.size()) {
            throw invalid(name, "빠진 제목이 있음");
        }
        return new PromptSections(textsByHeading);
    }

    private static void requireVariables(String name, String heading, String sectionText, Set<String> expected) {
        Set<String> found = new TreeSet<>();
        Matcher matcher = VARIABLE.matcher(sectionText);
        while (matcher.find()) {
            found.add(matcher.group(1));
        }
        String withoutVariables = matcher.replaceAll("");
        boolean strayBrace = withoutVariables.contains("{{") || withoutVariables.contains("}}");
        if (sectionText.isEmpty() || strayBrace || !found.equals(expected)) {
            throw invalid(name, "빈 문단이거나 바꿔 넣을 자리가 다름: " + heading);
        }
    }

    /** 제목에 딸린 글 */
    public String get(String heading) {
        String sectionText = textsByHeading.get(heading);
        if (sectionText == null) {
            throw new IllegalArgumentException("unknown prompt heading: " + heading);
        }
        return sectionText;
    }

    /** 플레이스홀더를 값으로 채운다. 값 안에 같은 모양의 글이 있어도 다시 채우지 않는다 */
    public static String fill(String template, Map<String, String> values) {
        Matcher matcher = VARIABLE.matcher(template);
        return matcher.replaceAll(found -> {
            String value = values.get(found.group(1));
            if (value == null) {
                throw new IllegalArgumentException("missing prompt value: " + found.group(1));
            }
            return Matcher.quoteReplacement(value);
        });
    }

    private static IllegalStateException invalid(String name, String reason) {
        return new IllegalStateException("invalid prompt " + name + ": " + reason);
    }
}
