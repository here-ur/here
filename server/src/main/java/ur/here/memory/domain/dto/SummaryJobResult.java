package ur.here.memory.domain.dto;

import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 시작한 요약 작업 하나. messages는 요약할 대화, context는 바로 앞 대화(맥락 파악용, 요약 대상 아님).
 * 결과를 저장할 때 memoryId와 lease가 맞아야 한다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class SummaryJobResult {

    private final UUID memoryId;
    private final UUID userId;
    private final UUID lease;
    private final List<SummaryMessage> messages;
    private final List<SummaryMessage> context;

    public static SummaryJobResult of(UUID memoryId, UUID userId, UUID lease, List<SummaryMessage> messages,
            List<SummaryMessage> context) {
        return new SummaryJobResult(memoryId, userId, lease, List.copyOf(messages), List.copyOf(context));
    }
}
