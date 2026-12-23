package ur.here.chat.service.reply;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ur.here.common.ai.FakeAiReplies;
import ur.here.common.exception.ErrorCode;

class AiReplyTest {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    @Test
    void 답과_검색_요청을_구분해서_읽는다() {
        // given
        JsonNode response = JSON_MAPPER.readTree(FakeAiReplies.searchRequested("서울 날씨"));

        // when
        AiReply aiReply = AiReply.read(response, true);

        // then
        assertThat(aiReply.getText()).isEmpty();
        assertThat(aiReply.getSearchCalls()).containsEntry("call_1", "{\"query\":\"서울 날씨\"}");
    }

    @Test
    void 검색을_허용하지_않았는데_검색을_요청하면_받지_않는다() {
        // given
        JsonNode response = JSON_MAPPER.readTree(FakeAiReplies.searchRequested("서울 날씨"));

        // when / then
        assertThatThrownBy(() -> AiReply.read(response, false))
                .extracting("errorCode").isEqualTo(ErrorCode.AI_INVALID_RESPONSE);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"status\":\"completed\"}",
            "{\"status\":\"incomplete\",\"output\":[]}",
            "{\"status\":\"completed\",\"output\":[{\"type\":\"file_search_call\"}]}",
            "{\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"role\":\"user\",\"content\":[]}]}"})
    void 끝나지_않았거나_모르는_형식의_응답은_받지_않는다(String body) {
        // given
        JsonNode response = JSON_MAPPER.readTree(body);

        // when / then
        assertThatThrownBy(() -> AiReply.read(response, true))
                .extracting("errorCode").isEqualTo(ErrorCode.AI_INVALID_RESPONSE);
    }
}
