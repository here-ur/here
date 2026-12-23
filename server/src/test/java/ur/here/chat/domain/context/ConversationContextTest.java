package ur.here.chat.domain.context;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import ur.here.memory.domain.LearnedPreferences;
import ur.here.memory.domain.enums.PreferenceValue;

class ConversationContextTest {

    private static final List<RelatedMemory> MEMORIES = List.of(
            RelatedMemory.of("산책을 좋아한다", Instant.parse("2026-12-01T00:00:00Z")));
    private static final LearnedPreferences NO_PREFERENCES = LearnedPreferences.empty();

    @Test
    void 거절한_화제는_기억과_요약으로_다시_꺼내지_않는다() {
        // given
        TurnAnalysis declined = TurnAnalysis.builder().turnCue(Optional.of(TurnCue.DECLINE)).build();

        // when
        ConversationContext context = ConversationContext.of(declined, MEMORIES, "지난 요약", NO_PREFERENCES);

        // then
        assertThat(context.getMemories()).isEmpty();
        assertThat(context.getChatSummary()).isEmpty();
    }

    @Test
    void 새_화제에는_관련_기억만_쓰고_지난_요약은_쓰지_않는다() {
        // given
        TurnAnalysis newTopic = TurnAnalysis.builder().newTopic(true).build();

        // when
        ConversationContext context = ConversationContext.of(newTopic, MEMORIES, "지난 요약", NO_PREFERENCES);

        // then
        assertThat(context.getMemories()).isEqualTo(MEMORIES);
        assertThat(context.getChatSummary()).isEmpty();
    }

    @Test
    void 농담을_원하지_않는_회원에게는_농담하지_않는다() {
        // given
        LearnedPreferences humorOff = LearnedPreferences.of(List.of(PreferenceValue.OFF));
        TurnAnalysis witty = TurnAnalysis.builder().turnStyle(Optional.of(TurnStyle.WIT)).toneGuidance("장난스럽게").build();

        // when
        ConversationContext context = ConversationContext.of(witty, MEMORIES, "", humorOff);

        // then
        assertThat(context.getAnalysis().getTurnStyle()).isEmpty();
        assertThat(context.getAnalysis().getToneGuidance()).isEmpty();
    }

    @Test
    void 농담을_원하지_않아도_힘든_기색에는_차분하게_답한다() {
        // given
        LearnedPreferences humorOff = LearnedPreferences.of(List.of(PreferenceValue.OFF));
        TurnAnalysis serious = TurnAnalysis.builder().turnStyle(Optional.of(TurnStyle.SERIOUS)).build();

        // when
        ConversationContext context = ConversationContext.of(serious, MEMORIES, "", humorOff);

        // then
        assertThat(context.getAnalysis().getTurnStyle()).contains(TurnStyle.SERIOUS);
    }
}
