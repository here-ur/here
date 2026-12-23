package ur.here.home.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.home.domain.dto.GreetingMemory;

/**
 * 홈 인사의 소재가 될 수 있는 기억(최근 것부터 8개까지). 민감하거나 싫어한다는 기억은 뺀다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class GreetingCandidates {

    private static final int MAX_MEMORIES = 8;
    /** 소재로 쓸 기억 요약의 최대 길이 */
    private static final int MAX_SUMMARY_CHARS = 902;

    private final List<GreetingMemory> memories;

    public static GreetingCandidates from(List<GreetingMemory> latestMemories) {
        List<GreetingMemory> candidates = new ArrayList<>();
        for (GreetingMemory memory : latestMemories) {
            if (candidates.size() < MAX_MEMORIES && isUsable(memory.getSummary())) {
                candidates.add(memory);
            }
        }
        return new GreetingCandidates(List.copyOf(candidates));
    }

    private static boolean isUsable(String summary) {
        return summary.length() <= MAX_SUMMARY_CHARS
                && !GreetingTopicFilter.isPrivate(summary)
                && !GreetingTopicFilter.isNegative(summary);
    }

    public boolean isEmpty() {
        return memories.isEmpty();
    }

    /** ID가 같고 요약에 topic이 그대로 들어 있는 기억의 요약 */
    Optional<String> findSummary(String memoryId, String topic) {
        for (GreetingMemory memory : memories) {
            String id = memory.getId().toString();
            if (id.equals(memoryId) && memory.getSummary().contains(topic)) {
                return Optional.of(memory.getSummary());
            }
        }
        return Optional.empty();
    }
}
