package ur.here.chat.controller;

import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import ur.here.chat.domain.ChatMessage;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.domain.enums.MessageRole;

/**
 * 요청 본문의 대화(messages)를 읽는다. 마지막은 회원의 말이어야 한다. 형식이 다르면 모두 같은 문구로 거절한다.
 */
final class ContextMessageReader {

    private static final int MAX_MESSAGES = 30;
    private static final int MAX_MESSAGE_CHARS = 8000;
    private static final int MAX_TOTAL_CHARS = 40_000;

    private ContextMessageReader() {
    }

    static List<ChatMessage> read(JsonNode messageNodes) {
        if (!messageNodes.isArray() || messageNodes.isEmpty() || messageNodes.size() > MAX_MESSAGES) {
            throw invalid();
        }
        List<ChatMessage> messages = new ArrayList<>();
        int totalChars = 0;
        for (JsonNode messageNode : messageNodes) {
            ChatMessage message = readMessage(messageNode);
            totalChars += message.getContent().length();
            messages.add(message);
        }
        if (totalChars > MAX_TOTAL_CHARS || !messages.getLast().isUser()) {
            throw invalid();
        }
        return messages;
    }

    private static ChatMessage readMessage(JsonNode node) {
        JsonNode roleNode = node.path("role");
        String roleText = roleNode.isString() ? roleNode.asString() : "";
        MessageRole role = MessageRole.find(roleText).orElseThrow(ContextMessageReader::invalid);
        JsonNode contentNode = node.path("content");
        String content = contentNode.isString() ? contentNode.asString() : "";
        if (content.isBlank() || content.length() > MAX_MESSAGE_CHARS) {
            throw invalid();
        }
        return ChatMessage.of(role, content);
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.INVALID_MESSAGES);
    }
}
