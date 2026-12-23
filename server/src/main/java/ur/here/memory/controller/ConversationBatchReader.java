package ur.here.memory.controller;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.domain.dto.ConversationBatchRequest;
import ur.here.memory.domain.dto.MessageRequest;
import ur.here.memory.domain.enums.MessageRole;

/**
 * 대화 저장 요청 본문(JSON)을 읽는다. 빠졌거나 형식이 다른 값은 모두 같은 문구로 거절한다.
 */
final class ConversationBatchReader {

    private static final Pattern UUID_TEXT = Pattern.compile("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");

    private ConversationBatchReader() {
    }

    static ConversationBatchRequest read(JsonNode body, Instant now) {
        UUID batchId = readId(body);
        JsonNode messageNodes = body.path("messages");
        if (!messageNodes.isArray() || messageNodes.size() > ConversationBatchRequest.MAX_MESSAGES) {
            throw invalid();
        }
        List<MessageRequest> messages = new ArrayList<>();
        for (JsonNode messageNode : messageNodes) {
            messages.add(readMessage(messageNode, now));
        }
        return ConversationBatchRequest.of(batchId, messages);
    }

    private static MessageRequest readMessage(JsonNode node, Instant now) {
        UUID id = readId(node);
        MessageRole role = readRole(node);
        JsonNode content = node.path("content");
        JsonNode at = node.path("at");
        if (!content.isString() || !at.isNumber()) {
            throw invalid();
        }
        Instant spokenAt = Instant.ofEpochMilli((long) at.asDouble());
        return MessageRequest.of(id, role, content.asString(), spokenAt, now);
    }

    private static UUID readId(JsonNode node) {
        JsonNode id = node.path("id");
        if (!id.isString() || !UUID_TEXT.matcher(id.asString()).matches()) {
            throw invalid();
        }
        return UUID.fromString(id.asString());
    }

    private static MessageRole readRole(JsonNode node) {
        JsonNode role = node.path("role");
        String roleText = role.isString() ? role.asString() : "";
        return MessageRole.find(roleText).orElseThrow(ConversationBatchReader::invalid);
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.INVALID_CONVERSATION_BATCH);
    }
}
