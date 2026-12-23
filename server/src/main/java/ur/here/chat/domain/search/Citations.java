package ur.here.chat.domain.search;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * 답에 붙는 출처 표기. AI가 직접 적은 링크는 지어냈을 수 있어 지우고, 검색에서 확인한 주소만 서버가 붙인다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class Citations {

    private static final int MAX_SHOWN = 5;
    /** "출처:"로 시작하는 줄부터 끝까지 */
    private static final Pattern SOURCE_SECTION = Pattern.compile(
            "^[ \\t]*(?:#{1,4}\\s*)?(?:\\*\\*)?(?:출처|참고\\s*(?:자료|링크)|sources?|references?)(?:\\*\\*)?\\s*[:：][\\s\\S]*",
            Pattern.CASE_INSENSITIVE | Pattern.MULTILINE | Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern MARKDOWN_LINK = Pattern.compile(
            "\\[([^\\]\\n]+)\\]\\((?:<https?://[^>\\n]+>|https?://[^\\s)]+)\\)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern BARE_URL = Pattern.compile("\\(?<?https?://[^\\s<>)]+>?\\)?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);
    /** 링크를 지운 뒤 문장부호 앞에 남은 빈칸 */
    private static final Pattern SPACE_BEFORE_MARK = Pattern.compile("[ \\t]+([.,!?])");
    private static final Pattern WRITTEN_CITATION = Pattern.compile(
            "(?:^|\\n)\\s*(?:출처|sources?)\\s*[:：]|\\]\\(<?https?://",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);

    /** AI가 답에 출처를 직접 적었는지 */
    public static boolean isIn(String reply) {
        return WRITTEN_CITATION.matcher(reply).find();
    }

    /** 출처 목록과 주소를 지운다. 링크가 걸린 글자는 남긴다 */
    public static String removeFrom(String text) {
        String withoutSection = SOURCE_SECTION.matcher(text).replaceFirst("");
        String withoutLinks = MARKDOWN_LINK.matcher(withoutSection).replaceAll("$1");
        String withoutUrls = BARE_URL.matcher(withoutLinks).replaceAll("");
        return SPACE_BEFORE_MARK.matcher(withoutUrls).replaceAll("$1").strip();
    }

    /** 답 뒤에 붙일 출처 줄. reply에 이미 있는 주소는 빼고 5개까지, 붙일 것이 없으면 빈 글자 */
    public static String format(List<WebSource> sources, String reply) {
        Map<String, String> titlesByUrl = new LinkedHashMap<>();
        for (WebSource source : sources) {
            if (!reply.contains(source.getUrl())) {
                titlesByUrl.put(source.getUrl(), source.getTitle());
            }
        }
        List<String> links = new ArrayList<>();
        titlesByUrl.forEach((url, title) -> {
            String safeUrl = url.replace("<", "%3C").replace(">", "%3E");
            links.add("[" + title + "](<" + safeUrl + ">)");
        });
        if (links.isEmpty()) {
            return "";
        }
        List<String> shownLinks = links.subList(0, Math.min(links.size(), MAX_SHOWN));
        return "\n\n출처: " + String.join(" · ", shownLinks);
    }
}
