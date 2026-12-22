package ur.here.memory.domain.dto;

import java.util.List;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.memory.domain.HistoryCursor;

/**
 * 이전 대화 한 쪽(말한 순서)과 다음 쪽 위치.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class HistoryPageResult {

    private final List<HistoryMessageResult> messages;
    /** 더 볼 대화가 없으면 null */
    private final HistoryCursor nextCursor;

    public static HistoryPageResult of(List<HistoryMessageResult> messages, HistoryCursor nextCursor) {
        return new HistoryPageResult(List.copyOf(messages), nextCursor);
    }

    /** 더 볼 대화가 없는 마지막 쪽 */
    public static HistoryPageResult lastPage(List<HistoryMessageResult> messages) {
        return new HistoryPageResult(List.copyOf(messages), null);
    }
}
