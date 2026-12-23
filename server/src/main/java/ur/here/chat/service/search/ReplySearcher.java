package ur.here.chat.service.search;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ur.here.chat.domain.search.Citations;
import ur.here.chat.domain.search.SearchQuery;
import ur.here.chat.domain.search.WebSearchResult;
import ur.here.common.exception.BusinessException;
import ur.here.common.quota.RequestKind;
import ur.here.common.quota.RequestQuota;

/**
 * 답하던 AI가 검색을 요청했을 때 대신 검색한다. 검색하지 못해도 답은 이어지도록 오류 대신 "확인하지 못함"을 돌려준다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReplySearcher {

    /** AI가 검색을 요청할 때 쓰는 도구 이름 */
    public static final String TOOL_NAME = "search_web";
    /** AI에 알려 주는 검색 도구 */
    public static final Map<String, Object> TOOL = Map.of(
            "type", "function",
            "name", TOOL_NAME,
            "description", "최신 뉴스·일정·공식 정보 또는 사용자가 찾아달라고 한 공개 정보를 웹에서 확인한다. "
                    + "개인 기억 조회나 감정 대화에는 사용하지 않는다. 식별정보·개인 사연을 제외한 일반 검색어만 전달한다.",
            "strict", true,
            "parameters", Map.of(
                    "type", "object",
                    "properties", Map.of("query", Map.of(
                            "type", "string",
                            "description", "개인정보 없는 짧은 공개 정보 검색어")),
                    "required", List.of("query"),
                    "additionalProperties", false));
    private static final int MAX_ARGUMENT_CHARS = 2048;

    private final WebSearcher webSearcher;
    private final RequestQuota requestQuota;
    private final JsonMapper jsonMapper;

    /** arguments는 AI가 적은 검색 인자. 검색할 수 없는 말이면 비어 있다 */
    public Optional<SearchQuery> findQuery(String arguments) {
        if (arguments.length() > MAX_ARGUMENT_CHARS) {
            return Optional.empty();
        }
        try {
            JsonNode body = jsonMapper.readTree(arguments);
            JsonNode query = body.path("query");
            boolean onlyQuery = body.isObject() && body.size() == 1 && query.isString();
            if (!onlyQuery) {
                return Optional.empty();
            }
            return SearchQuery.find(query.asString());
        } catch (JacksonException e) {
            return Optional.empty();
        }
    }

    /** 회원이 출처를 달라고 하지 않았으면 결과에서 출처를 뺀다(답에 주소를 옮겨 적지 않게) */
    public WebSearchResult search(UUID userId, SearchQuery searchQuery, boolean sourceRequested) {
        try {
            requestQuota.use(userId, RequestKind.CHAT);
        } catch (RuntimeException e) {
            log.warn("[웹 검색] 요청 한도 때문에 검색하지 않음 cause={}", BusinessException.causeOf(e));
            return WebSearchResult.unavailable();
        }
        WebSearchResult searchResult = webSearcher.search(searchQuery.getText());
        if (!searchResult.isAvailable() || sourceRequested) {
            return searchResult;
        }
        String text = Citations.removeFrom(searchResult.getText());
        if (text.isEmpty()) {
            return WebSearchResult.unavailable();
        }
        return WebSearchResult.found(text, List.of());
    }
}
