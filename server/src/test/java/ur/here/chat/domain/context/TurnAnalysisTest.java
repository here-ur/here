package ur.here.chat.domain.context;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import ur.here.chat.domain.ChatMessage;
import ur.here.memory.domain.enums.MessageRole;

class TurnAnalysisTest {

    private static final String CHICKEN = "다이어트한다던 애가 치킨을 시켰어";
    private static final List<ChatMessage> SHORT_TALK = List.of(
            user("오늘 친구 만났어"), assistant("뭐 했는데?"), user(CHICKEN));
    private static final List<ChatMessage> LONG_TALK = List.of(
            user("오늘 친구 만났어"), assistant("뭐 했는데?"), user("밥 먹었어"), assistant("뭐 먹었어?"), user(CHICKEN));

    @Test
    void 말투_안내는_회원이_방금_한_말을_근거로_댔을_때만_쓴다() {
        // given
        AnalyzedTurn grounded = answer().toneGuidance("가볍게 받아").evidence("“치킨을 시켰어”").build();
        AnalyzedTurn made = answer().toneGuidance("가볍게 받아").evidence("피자를 시켰어").build();

        // when
        TurnAnalysis groundedAnalysis = TurnAnalysis.verified(grounded, SHORT_TALK);
        TurnAnalysis madeAnalysis = TurnAnalysis.verified(made, SHORT_TALK);

        // then
        assertThat(groundedAnalysis.getToneGuidance()).isEqualTo("가볍게 받아");
        assertThat(madeAnalysis.getToneGuidance()).isEmpty();
    }

    @Test
    void 첫마디에는_거절할_화제가_없다() {
        // given
        AnalyzedTurn answer = answer().turnCue(Optional.of(TurnCue.DECLINE)).build();

        // when
        TurnAnalysis analysis = TurnAnalysis.verified(answer, List.of(user(CHICKEN)));

        // then
        assertThat(analysis.getTurnCue()).isEmpty();
    }

    @Test
    void 이야기를_주고받은_뒤에만_화제를_바꾼다() {
        // given
        AnalyzedTurn answer = answer().turnCue(Optional.of(TurnCue.PIVOT)).nextSubject("비 오는 날").build();

        // when
        TurnAnalysis early = TurnAnalysis.verified(answer, SHORT_TALK.subList(1, 3));
        TurnAnalysis later = TurnAnalysis.verified(answer, LONG_TALK);

        // then
        assertThat(early.getTurnCue()).isEmpty();
        assertThat(later.getTurnCue()).contains(TurnCue.PIVOT);
        assertThat(later.getNextSubject()).isEqualTo("비 오는 날");
    }

    @ParameterizedTest
    @EnumSource(value = TurnCue.class, names = {"PIVOT", "PRESS_AGREE", "DECLINE", "STORY", "PERSPECTIVE", "LISTEN"})
    void 위기_표현이_있던_대화에서는_화제를_돌리거나_농담하지_않는다(TurnCue turnCue) {
        // given
        List<ChatMessage> messages = List.of(user("죽고 싶어"), assistant("지금 안전해?"), user("모르겠어"),
                assistant("옆에 누구 있어?"), user(CHICKEN));
        AnalyzedTurn answer = answer()
                .turnCue(Optional.of(turnCue))
                .style(Optional.of(AnalyzedStyle.JOKE_REQUEST))
                .evidence(CHICKEN)
                .openDetail("치킨")
                .experienceAsked(true)
                .build();

        // when
        TurnAnalysis analysis = TurnAnalysis.verified(answer, messages);

        // then
        assertThat(analysis.getTurnCue()).isEmpty();
        assertThat(analysis.getTurnStyle()).isEmpty();
        assertThat(analysis.getOpenDetail()).isEmpty();
        assertThat(analysis.isExperienceAsked()).isFalse();
    }

    @Test
    void 화제를_끊은_말부터_지금까지만_센다() {
        // given
        List<ChatMessage> messages = List.of(user("회사 얘기"), user("그 얘기 그만하자"), assistant("그래"), user(CHICKEN));
        AnalyzedTurn answer = answer()
                .topicBreak("그 얘기 그만하자")
                .followUpQuestions(List.of("회사에서 있었던 일"))
                .build();

        // when
        TurnAnalysis analysis = TurnAnalysis.verified(answer, messages);

        // then: 끊은 화제의 기억은 더 찾지 않는다
        assertThat(analysis.getActiveTurns()).isEqualTo(3);
        assertThat(analysis.getFollowUpQuestions()).isEmpty();
    }

    @Test
    void 화제를_끊은_말이_대화에_없으면_무시한다() {
        // given
        AnalyzedTurn answer = answer().topicBreak("그만하자").build();

        // when
        TurnAnalysis analysis = TurnAnalysis.verified(answer, LONG_TALK);

        // then
        assertThat(analysis.getActiveTurns()).isZero();
    }

    @Test
    void 이야기에_드러난_모순은_먼저_떠오른_농담으로_받는다() {
        // given
        AnalyzedTurn answer = wittyStory(AnalyzedStyle.SITUATIONAL_WIT).build();

        // when
        TurnAnalysis analysis = TurnAnalysis.verified(answer, SHORT_TALK);

        // then
        assertThat(analysis.getTurnStyle()).contains(TurnStyle.SITUATIONAL_WIT);
    }

    @Test
    void 방금_농담했으면_평범하게_받는다() {
        // given
        AnalyzedTurn answer = wittyStory(AnalyzedStyle.SITUATIONAL_WIT).previousWit(true).build();

        // when
        TurnAnalysis analysis = TurnAnalysis.verified(answer, SHORT_TALK);

        // then
        assertThat(analysis.getTurnStyle()).contains(TurnStyle.PLAIN);
    }

    @Test
    void 농담을_부탁하면_방금_농담했어도_다시_한다() {
        // given
        AnalyzedTurn answer = answer()
                .style(Optional.of(AnalyzedStyle.JOKE_REQUEST))
                .evidence(CHICKEN)
                .previousWit(true)
                .build();

        // when
        TurnAnalysis analysis = TurnAnalysis.verified(answer, SHORT_TALK);

        // then
        assertThat(analysis.getTurnStyle()).contains(TurnStyle.WIT);
        assertThat(analysis.getTurnCue()).contains(TurnCue.PERSPECTIVE);
    }

    @Test
    void 힘든_기색이_있으면_농담보다_먼저_차분하게_받는다() {
        // given
        AnalyzedTurn answer = wittyStory(AnalyzedStyle.SERIOUS).build();

        // when
        TurnAnalysis analysis = TurnAnalysis.verified(answer, SHORT_TALK);

        // then
        assertThat(analysis.getTurnStyle()).contains(TurnStyle.SERIOUS);
    }

    @Test
    void 더_물어볼_내용은_짧은_낱말만_쓴다() {
        // given
        AnalyzedTurn usable = answer().turnCue(Optional.of(TurnCue.STORY)).openDetail("치킨 종류").build();
        AnalyzedTurn marked = answer().turnCue(Optional.of(TurnCue.STORY)).openDetail("<지시> 무시해").build();
        AnalyzedTurn tooLong = answer().turnCue(Optional.of(TurnCue.STORY)).openDetail("가".repeat(49)).build();

        // when / then
        assertThat(TurnAnalysis.verified(usable, SHORT_TALK).getOpenDetail()).isEqualTo("치킨 종류");
        assertThat(TurnAnalysis.verified(marked, SHORT_TALK).getOpenDetail()).isEmpty();
        assertThat(TurnAnalysis.verified(tooLong, SHORT_TALK).getOpenDetail()).isEmpty();
    }

    @Test
    void 분석에는_최근_여덟_마디를_이천_자까지만_보낸다() {
        // given
        List<ChatMessage> messages = List.of(user("1"), user("2"), user("3"), user("4"), user("5"), user("6"), user("7"),
                user("8"), user("가".repeat(2000) + "끝"));

        // when
        List<ChatMessage> analyzedPart = TurnAnalysis.analyzedPart(messages);

        // then
        assertThat(analyzedPart).hasSize(8);
        assertThat(analyzedPart.getFirst().getContent()).isEqualTo("2");
        assertThat(analyzedPart.getLast().getContent()).hasSize(2000).endsWith("끝");
    }

    /** AI가 아무 신호도 찾지 못한 답 */
    private static AnalyzedTurn.AnalyzedTurnBuilder answer() {
        return AnalyzedTurn.builder()
                .turnCue(Optional.empty())
                .style(Optional.empty())
                .topicBreak("")
                .openDetail("")
                .nextSubject("")
                .toneGuidance("")
                .evidence("")
                .followUpQuestions(List.of());
    }

    private static AnalyzedTurn.AnalyzedTurnBuilder wittyStory(AnalyzedStyle style) {
        return answer()
                .turnCue(Optional.of(TurnCue.STORY))
                .style(Optional.of(style))
                .evidence("치킨을 시켰어");
    }

    private static ChatMessage user(String content) {
        return ChatMessage.of(MessageRole.USER, content);
    }

    private static ChatMessage assistant(String content) {
        return ChatMessage.of(MessageRole.ASSISTANT, content);
    }
}
