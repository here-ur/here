package ur.here.memory.domain.dto;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 요약할 대화 한 줄(DB에 있는 그대로 암호문). role은 "user" 또는 "assistant".
 * 푸는 건 AI에 보내기 직전에 한다(풀다 실패해도 요약 시작 기록은 남아 시도 횟수가 쌓이게).
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class SummaryMessage {

    private final String role;
    private final String content;
    private final int contentKeyVersion;

    public static SummaryMessage of(String role, String content, int contentKeyVersion) {
        return new SummaryMessage(role, content, contentKeyVersion);
    }
}
