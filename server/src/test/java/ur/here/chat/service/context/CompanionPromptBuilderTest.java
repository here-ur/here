package ur.here.chat.service.context;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import ur.here.chat.domain.ChatMessage;
import ur.here.chat.domain.ConversationMode;
import ur.here.chat.domain.context.CompanionPrompt;
import ur.here.chat.domain.context.ConversationContext;
import ur.here.chat.domain.context.PromptOptions;
import ur.here.chat.domain.context.RelatedMemory;
import ur.here.chat.domain.context.TurnAnalysis;
import ur.here.member.domain.dto.CompanionProfile;
import ur.here.member.domain.enums.OnboardingQuestion;
import ur.here.memory.domain.LearnedPreferences;
import ur.here.memory.domain.enums.MessageRole;
import ur.here.memory.domain.enums.PreferenceValue;

class CompanionPromptBuilderTest {

    private static final RelatedMemory WALK = RelatedMemory.of("산책을 좋아한다", Instant.parse("2026-12-01T00:00:00Z"));

    private final CompanionPromptBuilder builder = new CompanionPromptBuilder(JsonMapper.builder().build());

    @Test
    void 캐릭터_이름과_회원이_정한_것을_지시문에_넣는다() {
        // given
        CompanionProfile profile = CompanionProfile.of("나비", "민수", "listen",
                Map.of(OnboardingQuestion.LATELY, "조금 지쳤어요"));

        // when
        String instructions = build(profile, ConversationContext.empty(), "회사 다녀왔어");

        // then
        assertThat(instructions).startsWith("너는 나비이다.")
                .contains("\"preferred_name\":\"민수\"")
                .contains("{\"question\":\"요즘 마음은 어때요?\",\"answer\":\"조금 지쳤어요\"}")
                .doesNotContain("{{");
    }

    @Test
    void 이름으로_부르지_말라고_했으면_회원_이름을_넣지_않는다() {
        // given
        CompanionProfile profile = CompanionProfile.of("나비", "민수", null, Map.of());
        LearnedPreferences preferences = LearnedPreferences.of(List.of(PreferenceValue.OMIT));

        // when
        String instructions = build(profile, contextOf(preferences), "회사 다녀왔어");

        // then
        assertThat(instructions).doesNotContain("민수");
    }

    @Test
    void 관련_기억과_요약을_자료로_넣는다() {
        // when
        String instructions = build(CompanionProfile.empty(), contextOf(LearnedPreferences.empty()), "회사 다녀왔어");

        // then
        assertThat(instructions).contains("[{\"summary\":\"산책을 좋아한다\",\"at\":\"2026-12-01T00:00:00Z\"}]")
                .contains("\"팀장과 다퉜다\"");
    }

    @Test
    void 인사만_하면_지난_이야기를_꺼내지_않는다() {
        // when
        String instructions = build(CompanionProfile.empty(), contextOf(LearnedPreferences.empty()), "안녕");

        // then
        assertThat(instructions).doesNotContain("산책을 좋아한다").doesNotContain("팀장과 다퉜다");
    }

    @Test
    void 지난_이야기를_다시_말할_때만_이전_대화를_넣는다() {
        // given
        List<ChatMessage> previousMessages = List.of(user("우산을 잃어버렸어"));

        // when
        CompanionPrompt recalling = builder.build(CompanionProfile.empty(), ConversationContext.empty(),
                optionsOf("저번에 말한 거 기억나?").previousMessages(previousMessages).build());
        CompanionPrompt talking = builder.build(CompanionProfile.empty(), ConversationContext.empty(),
                optionsOf("오늘 비가 와").previousMessages(previousMessages).build());

        // then
        assertThat(recalling.joined()).contains("우산을 잃어버렸어");
        assertThat(talking.joined()).doesNotContain("우산을 잃어버렸어");
    }

    @Test
    void 통화_중에는_최근_여덟_마디만_음성_AI에_넘긴다() {
        // given
        List<ChatMessage> messages = List.of(user("1"), user("2"), user("3"), user("4"), user("5"), user("6"), user("7"),
                user("8"), user("회사 다녀왔어"));

        // when
        Map<String, Object> liveContext = builder.liveTurnContext(contextOf(LearnedPreferences.empty()), messages);

        // then
        assertThat(liveContext).containsOnlyKeys("retrieved_memories", "chat_summary", "app_signals", "tone_guidance",
                "recent_messages");
        assertThat((List<?>) liveContext.get("recent_messages")).hasSize(8);
    }

    private String build(CompanionProfile profile, ConversationContext context, String latestText) {
        return builder.build(profile, context, optionsOf(latestText).build()).joined();
    }

    private static PromptOptions.PromptOptionsBuilder optionsOf(String latestText) {
        return PromptOptions.builder().mode(ConversationMode.CHAT).recentMessages(List.of(user(latestText)));
    }

    private static ConversationContext contextOf(LearnedPreferences preferences) {
        return ConversationContext.of(TurnAnalysis.none(), List.of(WALK), "팀장과 다퉜다", preferences);
    }

    private static ChatMessage user(String content) {
        return ChatMessage.of(MessageRole.USER, content);
    }
}
