package ur.here.chat.service.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ur.here.chat.domain.search.WebSearchResult;
import ur.here.chat.domain.search.WebSource;
import ur.here.common.ai.FakeAiReplies;
import ur.here.common.ai.FakeAiServer;
import ur.here.common.ai.TestAiClients;

class WebSearcherTest {

    private static final String QUERY = "오늘 서울 날씨";

    private final FakeAiServer server = FakeAiServer.start();
    private final WebSearcher webSearcher = new WebSearcher(TestAiClients.against(server));
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @AfterEach
    void stop() {
        server.close();
    }

    @Test
    void 검색한_글과_출처를_돌려준다() {
        // given: 출처 주소에 검색 제공사가 붙인 유입 표시가 있다
        Map<String, String> citation = FakeAiReplies.citation("날씨", "https://weather.example.com/seoul?utm_source=openai");
        server.reply(200, FakeAiReplies.searched("오늘은 맑아.", List.of(citation)));

        // when
        WebSearchResult result = webSearcher.search(QUERY);

        // then
        assertThat(result.isAvailable()).isTrue();
        assertThat(result.getText()).isEqualTo("오늘은 맑아.");
        assertThat(result.getSources()).extracting(WebSource::getUrl).containsExactly("https://weather.example.com/seoul");
    }

    @Test
    void AI에는_검색어만_보낸다() {
        // given
        server.reply(200, FakeAiReplies.searched("오늘은 맑아.", List.of()));

        // when
        webSearcher.search(QUERY);

        // then
        JsonNode sent = jsonMapper.readTree(server.received().getFirst().getBody());
        assertThat(sent.path("input").asString()).isEqualTo(QUERY);
    }

    @Test
    void 출처가_없으면_확인하지_못했다고_답한다() {
        // given
        server.reply(200, FakeAiReplies.searched("오늘은 맑아.", List.of()));

        // when
        WebSearchResult result = webSearcher.search(QUERY);

        // then
        assertThat(result).isEqualTo(WebSearchResult.unavailable());
    }

    @Test
    void 검색하지_않고_지어낸_답은_확인하지_못한_것으로_본다() {
        // given
        server.reply(200, FakeAiReplies.completed("오늘은 맑아."));

        // when
        WebSearchResult result = webSearcher.search(QUERY);

        // then
        assertThat(result).isEqualTo(WebSearchResult.unavailable());
    }

    @ParameterizedTest
    @ValueSource(strings = {"  ", "010-1234-5678 누구야", "me@example.com", "https://example.com 요약"})
    void 연락처나_주소가_든_말은_검색하지_않는다(String text) {
        // given / when
        WebSearchResult result = webSearcher.search(text);

        // then
        assertThat(result).isEqualTo(WebSearchResult.unavailable());
        assertThat(server.received()).isEmpty();
    }
}
