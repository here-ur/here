package ur.here.chat.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.databind.JsonNode;
import ur.here.chat.domain.ActiveTalk;
import ur.here.chat.domain.ChatMessage;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.domain.enums.MessageRole;

/**
 * 요청 본문에서 답할 대화를 읽는다. 허용한 값(역할, 내용, 쉰 시간)만 꺼내고 나머지는 AI에 보내지 않는다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ActiveTalkReader {

    private static final int MAX_MESSAGES = 60;
    private static final int MAX_MESSAGE_CHARS = 8000;
    private static final int MAX_TOTAL_CHARS = 60_000;
    private static final int MAX_NAME_CHARS = 100;
    /** 대화 원문을 보관하는 30일 */
    private static final long MAX_GAP_MINUTES = 30 * 24 * 60;

    static ActiveTalk read(JsonNode body) {
        checkName(body.path("name"));
        checkName(body.path("nickname"));
        JsonNode messageNodes = body.path("messages");
        JsonNode previousNodes = body.path("previousMessages");
        boolean previousSent = !previousNodes.isMissingNode();
        boolean validPrevious = !previousSent || previousNodes.isNull() || previousNodes.isArray();
        // 배열이 아니면 size()는 0
        int messageCount = messageNodes.size() + previousNodes.size();
        if (!messageNodes.isArray() || messageNodes.isEmpty() || !validPrevious || messageCount > MAX_MESSAGES) {
            throw invalid();
        }

        List<ChatMessage> messages = readMessages(messageNodes);
        List<ChatMessage> previousMessages = readMessages(previousNodes);
        if (countChars(messages) + countChars(previousMessages) > MAX_TOTAL_CHARS) {
            throw new BusinessException(ErrorCode.CHAT_TOO_LONG);
        }
        if (!messages.getLast().isUser()) {
            throw invalid();
        }
        OptionalLong minutesSincePrevious = messageCount > 1 ? readGap(body.path("gapMinutes")) : OptionalLong.empty();
        if (previousSent) {
            return ActiveTalk.of(previousMessages, messages, minutesSincePrevious);
        }
        return ActiveTalk.split(messages, minutesSincePrevious);
    }

    /** 예전 앱은 이름도 보낸다. 계정에 저장된 이름을 쓰므로 크기만 확인한다 */
    private static void checkName(JsonNode name) {
        if (name.isMissingNode()) {
            return;
        }
        if (!name.isString() || name.asString().length() > MAX_NAME_CHARS) {
            throw invalid();
        }
    }

    private static List<ChatMessage> readMessages(JsonNode messageNodes) {
        List<ChatMessage> messages = new ArrayList<>();
        for (JsonNode messageNode : messageNodes) {
            ChatMessage message = readMessage(messageNode);
            messages.add(message);
        }
        return messages;
    }

    private static ChatMessage readMessage(JsonNode node) {
        JsonNode roleNode = node.path("role");
        String roleText = roleNode.isString() ? roleNode.asString() : "";
        MessageRole role = MessageRole.find(roleText).orElseThrow(ActiveTalkReader::invalid);
        JsonNode contentNode = node.path("content");
        String content = contentNode.isString() ? contentNode.asString().strip() : "";
        if (content.isEmpty() || content.length() > MAX_MESSAGE_CHARS) {
            throw invalid();
        }
        return ChatMessage.of(role, content);
    }

    private static int countChars(List<ChatMessage> messages) {
        int chars = 0;
        for (ChatMessage message : messages) {
            chars += message.getContent().length();
        }
        return chars;
    }

    /** 참고하는 값이라 이상하면 거절하지 않고 없는 것으로 본다 */
    private static OptionalLong readGap(JsonNode gap) {
        double minutes = gap.isNumber() ? gap.asDouble() : Double.NaN;
        boolean validGap = minutes == Math.rint(minutes) && minutes >= 0 && minutes <= MAX_GAP_MINUTES;
        return validGap ? OptionalLong.of((long) minutes) : OptionalLong.empty();
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.INVALID_CHAT_REQUEST);
    }
}
