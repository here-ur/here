package ur.here.chat.domain.dto;

import java.util.List;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.chat.domain.WebSource;

/**
 * 웹 검색 결과. 확인하지 못했으면 available이 false이고, text에 고양이가 참고할 안내가 들어 있다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class WebSearchResult {

    private static final WebSearchResult UNAVAILABLE = new WebSearchResult(false,
            "검색으로 확인하지 못했어. 최신 정보라고 단정하지 마.", List.of());

    private final boolean available;
    private final String text;
    private final List<WebSource> sources;

    public static WebSearchResult found(String text, List<WebSource> sources) {
        return new WebSearchResult(true, text, List.copyOf(sources));
    }

    public static WebSearchResult unavailable() {
        return UNAVAILABLE;
    }
}
