package ur.here.memory.controller.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.memory.domain.HistoryCursor;
import ur.here.memory.domain.dto.HistoryMessageResult;
import ur.here.memory.domain.dto.HistoryPageResult;

/**
 * GET /api/conversations 응답. 더 볼 대화가 없으면 cursor는 null(빼지 않는다).
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class HistoryResponse {

    private final List<Message> messages;
    private final Cursor cursor;

    public static HistoryResponse from(HistoryPageResult historyPage) {
        List<Message> messages = historyPage.getMessages().stream().map(Message::from).toList();
        Cursor cursor = null;
        if (historyPage.getNextCursor() != null) {
            cursor = Cursor.from(historyPage.getNextCursor());
        }
        return new HistoryResponse(messages, cursor);
    }

    @Getter
    @EqualsAndHashCode
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Message {

        private final UUID id;
        private final String role;
        private final String content;
        /** 말한 시각(밀리초) */
        private final long at;

        private static Message from(HistoryMessageResult message) {
            String role = message.getRole().name().toLowerCase();
            long at = message.getCreatedAt().toEpochMilli();
            return new Message(message.getId(), role, message.getContent(), at);
        }
    }

    /** 앱은 이 값을 해석하지 않고 다음 요청의 before·id로 그대로 돌려보낸다. at은 마이크로초까지 남긴다 */
    @Getter
    @EqualsAndHashCode
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Cursor {

        private final Instant at;
        private final UUID id;

        private static Cursor from(HistoryCursor historyCursor) {
            return new Cursor(historyCursor.getCreatedAt(), historyCursor.getMessageId());
        }
    }
}
