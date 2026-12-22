package ur.here.memory.domain;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * AI가 낸 기억 정리 계획: 새 대화 요약, 합칠 기억 묶음, 버릴 기억.
 * 계획은 AI가 정하고, 서버는 규칙에 맞는지만 검사한다(Next의 validateMaintenancePlan과 같은 규칙).
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class MemoryOrganizePlan {

    /** 합칠 묶음 최대 수 */
    public static final int MAX_GROUPS = 10;
    /** 버릴 기억 최대 수 */
    public static final int MAX_DISCARDS = 30;
    /** 버릴 때 허용하는 이유(새 정보가 전혀 없음) */
    public static final String DISCARD_REASON = "no_new_information";

    private final String chatSummary;
    private final List<MergeGroup> groups;
    private final List<UUID> discards;

    /** AI를 부르지 않을 때(정리할 기억·대화가 없음): 대화 요약은 그대로, 합치기·버리기 없음 */
    public static MemoryOrganizePlan keep(String chatSummary) {
        return new MemoryOrganizePlan(chatSummary, List.of(), List.of());
    }

    /**
     * AI 답을 검사해 계획으로 만든다. 규칙에 안 맞으면 IllegalArgumentException(정리 실패로 남김).
     * @param shownIds AI에게 보여 준 기억 ID(이것만 합치거나 버릴 수 있음)
     * @param nightly 새벽 정리일 때만 버리기 허용
     * @param hasMessages 새 대화가 없으면 대화 요약은 이전 것을 그대로 둔다
     */
    public static MemoryOrganizePlan validated(String chatSummary, List<MergeGroup> groups, List<String> discardIds,
            List<String> discardReasons, Set<UUID> shownIds, boolean nightly, boolean hasMessages, String previousChatSummary) {
        boolean validSize = chatSummary.length() <= ChatContextState.MAX_SUMMARY_CHARS && groups.size() <= MAX_GROUPS
                && discardIds.size() <= MAX_DISCARDS;
        if (!validSize) {
            throw new IllegalArgumentException("invalid maintenance plan");
        }
        if (!nightly && !discardIds.isEmpty()) {
            throw new IllegalArgumentException("discard is only for nightly maintenance");
        }

        // 보여 준 기억만, 한 번씩만 쓸 수 있다
        Set<UUID> used = new HashSet<>();
        for (MergeGroup group : groups) {
            if (!group.isValid()) {
                throw new IllegalArgumentException("invalid merge group");
            }
            for (UUID id : group.getIds()) {
                use(id, shownIds, used);
            }
        }
        List<UUID> discards = new ArrayList<>();
        for (int i = 0; i < discardIds.size(); i++) {
            if (!DISCARD_REASON.equals(discardReasons.get(i))) {
                throw new IllegalArgumentException("invalid discard reason");
            }
            UUID id = parseId(discardIds.get(i));
            use(id, shownIds, used);
            discards.add(id);
        }

        // 대화 요약은 저장된 새 대화가 있을 때만 다시 쓴다
        String nextChatSummary = chatSummary;
        if (!hasMessages) {
            nextChatSummary = previousChatSummary;
        }
        return new MemoryOrganizePlan(nextChatSummary, List.copyOf(groups), List.copyOf(discards));
    }

    /** 같은 계획에 묶음만 바꾼 것(합친 요약의 임베딩을 붙일 때) */
    public MemoryOrganizePlan withGroups(List<MergeGroup> embeddedGroups) {
        return new MemoryOrganizePlan(chatSummary, List.copyOf(embeddedGroups), discards);
    }

    /** AI가 낸 ID 글자를 UUID로. 형식이 틀리면 보여 주지 않은 기억과 같게 취급 */
    public static UUID parseId(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid memory reference");
        }
    }

    private static void use(UUID id, Set<UUID> shownIds, Set<UUID> used) {
        if (!shownIds.contains(id) || !used.add(id)) {
            throw new IllegalArgumentException("invalid memory reference");
        }
    }
}
