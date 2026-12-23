package ur.here.chat.domain.search;

import java.util.Optional;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 웹 검색어: 300자까지, 연락처·주민번호·키·주소(URL)로 보이는 말은 쓰지 않는다.
 * 흔한 개인정보만 거르며 모두 찾아낸다는 보장은 아니다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class SearchQuery {

    private static final int MAX_CHARS = 300;
    private static final Pattern CONTROL_CHARS = Pattern.compile("[\\u0000-\\u001f\\u007f]");
    private static final Pattern PERSONAL_INFO = Pattern.compile(
            "[\\w.+-]+@[\\w.-]+\\.[a-z]{2,}" // 이메일
                    + "|(?:\\+?82[- ]?|0)1[016789][- ]?\\d{3,4}[- ]?\\d{4}" // 휴대폰 번호
                    + "|\\b\\d{6}[- ]?[1-4]\\d{6}\\b" // 주민등록번호
                    + "|(?:Bearer\\s|sk-|runyour-v1-)" // 토큰·키
                    + "|https?:\\/\\/",
            Pattern.CASE_INSENSITIVE);

    private final String text;

    /** 검색에 쓸 수 없는 말이면 비어 있다 */
    public static Optional<SearchQuery> find(String text) {
        String query = text.strip();
        if (query.isEmpty() || query.length() > MAX_CHARS) {
            return Optional.empty();
        }
        if (CONTROL_CHARS.matcher(query).find() || PERSONAL_INFO.matcher(query).find()) {
            return Optional.empty();
        }
        return Optional.of(new SearchQuery(query));
    }
}
