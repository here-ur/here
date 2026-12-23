package ur.here.memory.domain.dto;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.memory.domain.ConversationMemory;

/**
 * 시작한 새벽 정리 작업 하나. memories는 AI에게 보여 줄 기억(오늘 안 본 것 + 가장 비슷한 것), messages는 대화 요약에 반영할 대화.
 * 요약·원문은 DB에 있는 그대로 암호문이다(복호화는 AI에 보내기 직전).
 * 저장할 때 대화 요약 버전(revision)과 기억들의 마지막 변경 시각이 그대로인지 다시 확인한다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class MemoryOrganizeJobResult {

    private final UUID runId;
    private final UUID userId;
    private final long revision;
    private final List<ConversationMemory> memories;
    private final List<SummaryMessage> messages;
    private final List<UUID> batchIds;
    private final String chatSummary;
    private final int chatSummaryKeyVersion;

    public static MemoryOrganizeJobResult of(UUID runId, UUID userId, long revision, List<ConversationMemory> memories,
            List<SummaryMessage> messages, List<UUID> batchIds, String chatSummary, int chatSummaryKeyVersion) {
        return new MemoryOrganizeJobResult(runId, userId, revision, List.copyOf(memories), List.copyOf(messages), List.copyOf(batchIds),
                chatSummary, chatSummaryKeyVersion);
    }

    /** AI에게 보여 준 기억 ID */
    public Set<UUID> shownIds() {
        Set<UUID> ids = new HashSet<>();
        for (ConversationMemory memory : memories) {
            ids.add(memory.getId());
        }
        return ids;
    }

    /** 합칠 묶음에서 남길 기억: 가장 먼저 만든 것(같으면 ID 순). 나머지는 이 기억으로 합쳐진다 */
    public UUID mergeTargetOf(List<UUID> ids) {
        List<ConversationMemory> group = new ArrayList<>();
        for (ConversationMemory memory : memories) {
            if (ids.contains(memory.getId())) {
                group.add(memory);
            }
        }
        Comparator<ConversationMemory> oldestFirst = Comparator.comparing(ConversationMemory::getCreatedAt)
                .thenComparing(ConversationMemory::getId);
        group.sort(oldestFirst);
        return group.getFirst().getId();
    }

    /** 시작할 때 본 기억의 마지막 변경 시각(저장 직전 비교용) */
    public Instant updatedAtOf(UUID memoryId) {
        for (ConversationMemory memory : memories) {
            if (memory.getId().equals(memoryId)) {
                return memory.getUpdatedAt();
            }
        }
        return null;
    }
}
