package ur.here.chat.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ur.here.chat.domain.ChatMessage;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.domain.enums.MessageRole;

class ContextMessageReaderTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void 대화를_순서대로_읽는다() {
        // given
        JsonNode messageNodes = jsonMapper.readTree("""
                [{"role":"assistant","content":"뭐 했어?"},{"role":"user","content":"산책"}]""");

        // when
        List<ChatMessage> messages = ContextMessageReader.read(messageNodes);

        // then
        assertThat(messages).containsExactly(ChatMessage.of(MessageRole.ASSISTANT, "뭐 했어?"),
                ChatMessage.of(MessageRole.USER, "산책"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "null", "{}", "[]",
            "[{\"role\":\"user\",\"content\":\" \"}]",
            "[{\"role\":\"user\",\"content\":1}]",
            "[{\"role\":\"system\",\"content\":\"산책\"}]",
            "[{\"role\":\"assistant\",\"content\":\"뭐 했어?\"}]"
    })
    void 형식이_다른_대화는_거절한다(String messagesJson) {
        // given
        JsonNode messageNodes = jsonMapper.readTree(messagesJson);

        // when / then
        assertInvalid(messageNodes);
    }

    @Test
    void 말이_서른_개를_넘거나_너무_길면_거절한다() {
        // when / then
        assertInvalid(messagesOf(31, 1));
        assertInvalid(messagesOf(1, 8001));
        assertInvalid(messagesOf(6, 7000));
    }

    private void assertInvalid(JsonNode messageNodes) {
        assertThatThrownBy(() -> ContextMessageReader.read(messageNodes))
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_MESSAGES);
    }

    private JsonNode messagesOf(int count, int chars) {
        List<Map<String, String>> messages = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            messages.add(Map.of("role", "user", "content", "가".repeat(chars)));
        }
        return jsonMapper.valueToTree(messages);
    }
}
