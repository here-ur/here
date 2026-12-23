package ur.here.chat.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.chat.domain.context.CasualOpening;
import ur.here.chat.domain.context.SoundAnnotation;
import ur.here.common.safety.CrisisSignal;

/**
 * 답할 대화를 지금 이어지는 대화(messages)와 그 이전 대화(previousMessages)로 나눈 것.
 * messages의 마지막은 항상 답할 회원의 말이다. 대화 내용이 있어 toString을 만들지 않는다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ActiveTalk {

    /** 이만큼 쉬었다 말하면 새 대화로 본다 */
    private static final long NEW_TALK_MINUTES = 240;
    /** 인사한 지 이 정도(인사 포함)밖에 안 됐으면 인사부터 새 대화로 본다 */
    private static final int GREETING_REACH = 3;

    private final List<ChatMessage> messages;
    private final List<ChatMessage> previousMessages;
    /** 앞선 말과 이번 말 사이의 시간 */
    private final OptionalLong minutesSincePrevious;

    /** 앱이 이전 대화를 따로 나눠 보냈을 때 */
    public static ActiveTalk of(List<ChatMessage> previousMessages, List<ChatMessage> messages,
            OptionalLong minutesSincePrevious) {
        return create(previousMessages, messages, minutesSincePrevious);
    }

    /** 나누지 않고 보내는 예전 앱: 쉰 시간과 인사를 보고 서버가 나눈다 */
    public static ActiveTalk split(List<ChatMessage> messages, OptionalLong minutesSincePrevious) {
        int start = findStart(messages, minutesSincePrevious);
        List<ChatMessage> previousMessages = messages.subList(0, start);
        List<ChatMessage> activeMessages = messages.subList(start, messages.size());
        return create(previousMessages, activeMessages, minutesSincePrevious);
    }

    private static ActiveTalk create(List<ChatMessage> previousMessages, List<ChatMessage> messages,
            OptionalLong minutesSincePrevious) {
        // 답할 말은 소리 표시뿐이어도 남긴다
        List<ChatMessage> activeMessages = withoutSounds(messages.subList(0, messages.size() - 1));
        activeMessages.add(messages.getLast());
        List<ChatMessage> spokenPrevious = withoutSounds(previousMessages);
        return new ActiveTalk(List.copyOf(activeMessages), List.copyOf(spokenPrevious), minutesSincePrevious);
    }

    /** 지금 대화가 시작되는 위치 */
    private static int findStart(List<ChatMessage> messages, OptionalLong minutesSincePrevious) {
        int size = messages.size();
        if (minutesSincePrevious.isPresent() && minutesSincePrevious.getAsLong() >= NEW_TALK_MINUTES) {
            return size - 1;
        }
        if (!isCheckIn(messages.getLast())) {
            return 0;
        }
        for (int i = size - 1; i > 0 && size - i <= GREETING_REACH; i--) {
            ChatMessage message = messages.get(i);
            if (message.isUser() && CasualOpening.isGreeting(message.getContent())) {
                return i;
            }
        }
        return 0;
    }

    /** "뭐해?"처럼 인사 다음에 가볍게 건네는 말 */
    private static boolean isCheckIn(ChatMessage message) {
        String content = message.getContent();
        return CasualOpening.isIn(content) && !CasualOpening.isGreeting(content);
    }

    private static List<ChatMessage> withoutSounds(List<ChatMessage> messages) {
        List<ChatMessage> spokenMessages = new ArrayList<>();
        for (ChatMessage message : messages) {
            boolean soundOnly = message.isUser() && SoundAnnotation.isOnly(message.getContent());
            if (!soundOnly) {
                spokenMessages.add(message);
            }
        }
        return spokenMessages;
    }

    /** 답할 회원의 말 */
    public ChatMessage latest() {
        return messages.getLast();
    }

    /** 지금 대화에서 회원이 위기 표현을 했는지 */
    public boolean hasCrisis() {
        for (ChatMessage message : messages) {
            if (message.isUser() && CrisisSignal.isIn(message.getContent())) {
                return true;
            }
        }
        return false;
    }

    /** 답할 때 볼 대화. 가볍게 건넨 말에는 앞선 대화를 끌어오지 않고, 위기 표현이 있었으면 모두 본다 */
    public List<ChatMessage> messagesToAnswer() {
        if (!hasCrisis() && isCheckIn(latest())) {
            return List.of(latest());
        }
        return messages;
    }
}
