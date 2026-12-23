package ur.here.memory.domain.dto;

import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.memory.domain.ConversationMessage;

/**
 * 요약할 대화 한 줄(DB에 있는 그대로 암호문). role은 "user" 또는 "assistant".
 * 복호화는 AI에 보내기 직전에 한다(복호화에 실패해도 요약 시작 기록은 남아 시도 횟수가 쌓이게).
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class SummaryMessage {

    private final String role;
    private final String content;
    private final int contentKeyVersion;
    /** 말한 시각(새벽 정리에서 AI에 함께 보냄) */
    private final Instant createdAt;

    public static SummaryMessage of(String role, String content, int contentKeyVersion, Instant createdAt) {
        return new SummaryMessage(role, content, contentKeyVersion, createdAt);
    }

    /** 저장된 대화 한 줄을 작업에 담을 모양(암호문 그대로)으로 */
    public static SummaryMessage from(ConversationMessage message) {
        String role = message.getRole().name().toLowerCase();
        return new SummaryMessage(role, message.getContent(), message.getContentKeyVersion(), message.getCreatedAt());
    }
}
