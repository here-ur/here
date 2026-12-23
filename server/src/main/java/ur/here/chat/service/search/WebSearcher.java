package ur.here.chat.service.search;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import ur.here.chat.domain.search.SearchQuery;
import ur.here.chat.domain.search.WebSearchResult;
import ur.here.chat.domain.search.WebSource;
import ur.here.common.ai.AiClient;
import ur.here.common.ai.PromptText;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

/**
 * 공개 웹 검색. 검색어만 보내고 대화 내용이나 기억은 붙이지 않는다. 검색어와 결과는 로그에 남기지 않는다.
 * 실제로 검색했고 출처가 하나 이상 있을 때만 결과로 인정한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebSearcher {

    private static final Duration AI_TIMEOUT = Duration.ofSeconds(20);
    private static final int MAX_TEXT_CHARS = 6000;
    private static final int MAX_SOURCES = 5;
    /** 제공사가 본문에 섞어 넣는 출처 표시(화면에 보이지 않는 글자로 감싸져 있다) */
    private static final Pattern CITATION_MARK = Pattern.compile("\\uE200cite\\uE202[^\\uE201]*\\uE201");
    private static final String INSTRUCTIONS = PromptText.load("prompts/web-search.md");

    private final AiClient aiClient;

    /** 검색할 수 없는 말이거나 확인하지 못하면 오류 대신 "확인하지 못함" 결과를 돌려준다 */
    public WebSearchResult search(String text) {
        Optional<SearchQuery> searchQuery = SearchQuery.find(text);
        if (searchQuery.isEmpty() || !aiClient.isConfigured()) {
            return WebSearchResult.unavailable();
        }
        try {
            String query = searchQuery.get().getText();
            JsonNode answer = aiClient.webSearch(INSTRUCTIONS, query, AI_TIMEOUT);
            return readAnswer(answer);
        } catch (RuntimeException e) {
            log.warn("[웹 검색] 확인하지 못함 cause={}", BusinessException.causeOf(e));
            return WebSearchResult.unavailable();
        }
    }

    private static WebSearchResult readAnswer(JsonNode answer) {
        boolean completed = "completed".equals(answer.path("status").asString(""));
        if (!completed || !hasSearched(answer)) {
            throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
        }
        List<String> texts = new ArrayList<>();
        Map<String, WebSource> sourcesByUrl = new LinkedHashMap<>();
        for (JsonNode part : textPartsOf(answer)) {
            texts.add(part.path("text").asString());
            addSources(sourcesByUrl, part.path("annotations"));
        }
        String joinedText = String.join("\n", texts);
        String text = CITATION_MARK.matcher(joinedText).replaceAll("").strip();
        if (text.isEmpty() || text.length() > MAX_TEXT_CHARS || sourcesByUrl.isEmpty()) {
            throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
        }
        List<WebSource> sources = List.copyOf(sourcesByUrl.values());
        return WebSearchResult.found(text, sources);
    }

    /** 검색 도구를 실제로 써서 끝냈는지 */
    private static boolean hasSearched(JsonNode answer) {
        for (JsonNode item : answer.path("output")) {
            boolean searchCall = "web_search_call".equals(item.path("type").asString(""));
            if (searchCall && "completed".equals(item.path("status").asString(""))) {
                return true;
            }
        }
        return false;
    }

    private static List<JsonNode> textPartsOf(JsonNode answer) {
        List<JsonNode> textParts = new ArrayList<>();
        for (JsonNode item : answer.path("output")) {
            boolean assistantMessage = "message".equals(item.path("type").asString(""))
                    && "assistant".equals(item.path("role").asString(""));
            if (!assistantMessage) {
                continue;
            }
            for (JsonNode part : item.path("content")) {
                if ("output_text".equals(part.path("type").asString("")) && part.path("text").isString()) {
                    textParts.add(part);
                }
            }
        }
        return textParts;
    }

    /** 같은 주소는 하나로 합쳐 다섯 개까지 담는다 */
    private static void addSources(Map<String, WebSource> sourcesByUrl, JsonNode annotations) {
        for (JsonNode annotation : annotations) {
            JsonNode title = annotation.path("title");
            JsonNode url = annotation.path("url");
            boolean citation = "url_citation".equals(annotation.path("type").asString("")) && title.isString() && url.isString();
            if (!citation || sourcesByUrl.size() >= MAX_SOURCES) {
                continue;
            }
            Optional<WebSource> source = WebSource.find(title.asString(), url.asString());
            source.ifPresent(found -> sourcesByUrl.put(found.getUrl(), found));
        }
    }
}
