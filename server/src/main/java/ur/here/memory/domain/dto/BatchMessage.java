package ur.here.memory.domain.dto;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 배치 지문을 만들 대화 한 건(원문). at은 앱이 보낸 시각 문자열 그대로.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class BatchMessage {

    private final String id;
    private final String role;
    private final String at;
    private final String content;

    public static BatchMessage of(String id, String role, String at, String content) {
        return new BatchMessage(id, role, at, content);
    }
}
