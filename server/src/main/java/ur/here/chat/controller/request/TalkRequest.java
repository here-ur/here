package ur.here.chat.controller.request;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.chat.domain.ActiveTalk;
import ur.here.chat.domain.ChatMessage;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.exception.ReplyFailedException;
import ur.here.common.request.RequestBodyRule;

/** 고양이의 답을 받을 대화. 글 대화와 통화 중 위임이 같이 쓴다. 제한 시간은 ChatService.REPLY_TIMEOUT과 같다 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // Jackson 전용
@RequestBodyRule(maxBytes = 256 * 1024, timeoutSeconds = 45, withCrisis = true,
        notJson = ErrorCode.CHAT_JSON_REQUIRED, tooLarge = ErrorCode.CHAT_TOO_LONG, timeout = ErrorCode.AI_TIMEOUT,
        unreadable = ErrorCode.INVALID_CHAT_REQUEST, invalid = ErrorCode.INVALID_CHAT_REQUEST)
abstract class TalkRequest {

    private static final int MAX_MESSAGES = 60;
    private static final int MAX_MESSAGE_CHARS = 8000;
    private static final int MAX_NAME_CHARS = 100;
    private static final int MAX_TOTAL_CHARS = 60_000;
    /** 대화 원문을 보관하는 30일 */
    private static final long MAX_GAP_MINUTES = 30 * 24 * 60;

    /** 예전 앱은 이름도 보낸다. 계정에 저장된 이름을 쓰므로 크기만 확인한다 */
    @JsonSetter(nulls = Nulls.FAIL)
    private String name;
    @JsonSetter(nulls = Nulls.FAIL)
    private String nickname;
    private List<TalkMessage> messages;
    /** 이전 대화. 나누지 않고 보내는 예전 앱에는 없다 */
    private List<TalkMessage> previousMessages;
    /** 앞선 말과 이번 말 사이의 시간(분) */
    private Double gapMinutes;

    public ActiveTalk toActiveTalk() {
        if (isTooLongName(name) || isTooLongName(nickname)) {
            throw failure(ErrorCode.INVALID_CHAT_REQUEST);
        }
        List<TalkMessage> sentPrevious = previousMessages == null ? List.of() : previousMessages;
        if (messages == null || messages.isEmpty() || messages.size() + sentPrevious.size() > MAX_MESSAGES) {
            throw failure(ErrorCode.INVALID_CHAT_REQUEST);
        }
        List<ChatMessage> activeMessages = toChatMessages(messages);
        List<ChatMessage> earlierMessages = toChatMessages(sentPrevious);
        if (countChars(activeMessages) + countChars(earlierMessages) > MAX_TOTAL_CHARS) {
            throw failure(ErrorCode.CHAT_TOO_LONG);
        }
        if (!activeMessages.getLast().isUser()) {
            throw failure(ErrorCode.INVALID_CHAT_REQUEST);
        }
        boolean firstMessage = activeMessages.size() + earlierMessages.size() == 1;
        OptionalLong minutesSincePrevious = firstMessage ? OptionalLong.empty() : findGap();
        if (previousMessages == null) {
            return ActiveTalk.split(activeMessages, minutesSincePrevious);
        }
        return ActiveTalk.of(earlierMessages, activeMessages, minutesSincePrevious);
    }

    private static boolean isTooLongName(String text) {
        return text != null && text.length() > MAX_NAME_CHARS;
    }

    private static List<ChatMessage> toChatMessages(List<TalkMessage> talkMessages) {
        List<ChatMessage> chatMessages = new ArrayList<>();
        for (TalkMessage talkMessage : talkMessages) {
            if (talkMessage == null || !talkMessage.isValid()) {
                throw failure(ErrorCode.INVALID_CHAT_REQUEST);
            }
            String content = talkMessage.getContent().strip();
            if (content.length() > MAX_MESSAGE_CHARS) {
                throw failure(ErrorCode.INVALID_CHAT_REQUEST);
            }
            ChatMessage chatMessage = ChatMessage.of(talkMessage.toRole(), content);
            chatMessages.add(chatMessage);
        }
        return chatMessages;
    }

    private static int countChars(List<ChatMessage> chatMessages) {
        int chars = 0;
        for (ChatMessage chatMessage : chatMessages) {
            chars += chatMessage.getContent().length();
        }
        return chars;
    }

    /** 참고하는 값이라 이상하면 거절하지 않고 없는 것으로 본다 */
    private OptionalLong findGap() {
        boolean validGap = gapMinutes != null && gapMinutes == Math.rint(gapMinutes)
                && gapMinutes >= 0 && gapMinutes <= MAX_GAP_MINUTES;
        return validGap ? OptionalLong.of(gapMinutes.longValue()) : OptionalLong.empty();
    }

    /** 답하기 전의 실패라 위기 여부는 false로 답한다 */
    static ReplyFailedException failure(ErrorCode errorCode) {
        BusinessException cause = new BusinessException(errorCode);
        return new ReplyFailedException(cause, false);
    }
}
