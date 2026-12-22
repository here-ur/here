package ur.here.memory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MemoryOrganizePlanTest {

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private final UUID c = UUID.randomUUID();
    private final Set<UUID> shown = Set.of(a, b, c);

    private MemoryOrganizePlan validated(List<MergeGroup> groups, List<String> discardIds, boolean hasMessages) {
        List<String> reasons = discardIds.stream().map(id -> MemoryOrganizePlan.DISCARD_REASON).toList();
        return MemoryOrganizePlan.validated("새 대화 요약", groups, discardIds, reasons, shown, true, hasMessages, "이전 대화 요약");
    }

    @Test
    void AI에_보낸_기억을_합치거나_버리라는_답은_받아들인다() {
        // given
        List<MergeGroup> groups = List.of(MergeGroup.of(List.of(a, b), "합친 요약"));
        List<String> discards = List.of(c.toString());

        // when
        MemoryOrganizePlan plan = validated(groups, discards, true);

        // then
        assertThat(plan.getGroups()).hasSize(1);
        assertThat(plan.getDiscards()).containsExactly(c);
        assertThat(plan.getChatSummary()).isEqualTo("새 대화 요약");
    }

    @Test
    void AI에_보내지_않은_기억을_합치라는_답은_거절한다() {
        // given
        UUID unknown = UUID.randomUUID();
        List<MergeGroup> groups = List.of(MergeGroup.of(List.of(a, unknown), "합친 요약"));

        // when / then
        assertThatThrownBy(() -> validated(groups, List.of(), true)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 같은_기억을_합치면서_버리기도_하라는_답은_거절한다() {
        // given: a를 합치면서 버리기도 함
        List<MergeGroup> groups = List.of(MergeGroup.of(List.of(a, b), "합친 요약"));
        List<String> discards = List.of(a.toString());

        // when / then
        assertThatThrownBy(() -> validated(groups, discards, true)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 기억_하나만_골라_합치라는_답은_거절한다() {
        // given
        List<MergeGroup> groups = List.of(MergeGroup.of(List.of(a), "합친 요약"));

        // when / then
        assertThatThrownBy(() -> validated(groups, List.of(), true)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 합친_요약이_850자를_넘는_답은_거절한다() {
        // given
        List<MergeGroup> groups = List.of(MergeGroup.of(List.of(a, b), "가".repeat(851)));

        // when / then
        assertThatThrownBy(() -> validated(groups, List.of(), true)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 대화_요약이_2400자를_넘는_답은_거절한다() {
        // given / when / then
        assertThatThrownBy(() -> MemoryOrganizePlan.validated("가".repeat(2401), List.of(), List.of(), List.of(), shown, true, true, ""))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 대화_직후_정리에서_기억을_버리라는_답은_거절한다() {
        // given / when / then
        List<String> discards = List.of(a.toString());
        List<String> reasons = List.of(MemoryOrganizePlan.DISCARD_REASON);
        assertThatThrownBy(() -> MemoryOrganizePlan.validated("요약", List.of(), discards, reasons, shown, false, true, ""))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 오래됐다는_이유로_기억을_버리라는_답은_거절한다() {
        // given / when / then
        List<String> discards = List.of(a.toString());
        List<String> reasons = List.of("too_old");
        assertThatThrownBy(() -> MemoryOrganizePlan.validated("요약", List.of(), discards, reasons, shown, true, true, ""))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 새_대화가_없으면_이전_대화_요약을_그대로_둔다() {
        // given / when
        MemoryOrganizePlan plan = validated(List.of(), List.of(), false);

        // then
        assertThat(plan.getChatSummary()).isEqualTo("이전 대화 요약");
    }
}
