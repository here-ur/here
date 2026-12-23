package ur.here.chat.domain.search;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;

/**
 * 웹 검색 결과의 출처(제목과 https 주소). 화면에 누를 수 있는 링크로 나가므로 공개 웹 주소만 받는다.
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class WebSource {

    private static final int MAX_URL_CHARS = 2000;
    private static final int MAX_TITLE_CHARS = 120;
    /** 내 컴퓨터나 내부망 주소 */
    private static final Pattern PRIVATE_HOST = Pattern.compile("^(localhost|127\\.|10\\.|192\\.168\\.|169\\.254\\.|\\[)",
            Pattern.CASE_INSENSITIVE);
    /** 링크 표기를 깨뜨리는 글자 */
    private static final Pattern LINK_CHARS = Pattern.compile("[\\[\\]<>\\r\\n]");
    /** 검색 제공사가 붙이는 유입 표시 */
    private static final Pattern UTM_SOURCE = Pattern.compile("(^|&)utm_source=[^&]*");

    private final String title;
    private final String url;

    /** 안전한 공개 주소가 아니면 비어 있다 */
    public static Optional<WebSource> find(String title, String url) {
        if (url.length() > MAX_URL_CHARS) {
            return Optional.empty();
        }
        URI uri;
        try {
            uri = new URI(url.strip());
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
        if (!isPublicHttps(uri)) {
            return Optional.empty();
        }
        String plainTitle = LINK_CHARS.matcher(title).replaceAll("");
        String shortTitle = plainTitle.substring(0, Math.min(plainTitle.length(), MAX_TITLE_CHARS));
        String shownTitle = shortTitle.isEmpty() ? uri.getHost() : shortTitle;
        return Optional.of(new WebSource(shownTitle, withoutUtmSource(uri)));
    }

    private static boolean isPublicHttps(URI uri) {
        String host = uri.getHost();
        return "https".equalsIgnoreCase(uri.getScheme())
                && host != null
                && host.contains(".")
                && uri.getRawUserInfo() == null
                && !PRIVATE_HOST.matcher(host).find();
    }

    private static String withoutUtmSource(URI uri) {
        String url = uri.toString();
        String query = uri.getRawQuery();
        if (query == null) {
            return url;
        }
        String cleaned = UTM_SOURCE.matcher(query).replaceAll("");
        String cleanedQuery = cleaned.startsWith("&") ? cleaned.substring(1) : cleaned;
        String replacement = cleanedQuery.isEmpty() ? "" : "?" + cleanedQuery;
        return url.replace("?" + query, replacement);
    }
}
