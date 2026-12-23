package ur.here;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import ur.here.chat.domain.ChatMessage;
import ur.here.chat.domain.context.ConversationContext;
import ur.here.chat.domain.context.RelatedMemory;
import ur.here.chat.domain.context.TurnCue;
import ur.here.chat.service.context.ConversationContextLoader;
import ur.here.common.ai.FakeAiReplies;
import ur.here.common.crypto.EncryptedField;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.domain.dto.PendingTurnRequest;
import ur.here.memory.domain.enums.MessageRole;
import ur.here.memory.domain.enums.PreferenceKey;
import ur.here.memory.domain.enums.PreferenceValue;
import ur.here.memory.domain.enums.SummaryTable;

/**
 * 답하기 전에 모으는 자료(관련 기억, 누적 요약, 대화 선호, 말 분석). 글·음성 대화가 쓴다.
 */
class ConversationContextDbTest extends AiApiDbTest {

    private static final float[] EMBEDDING = FakeAiReplies.vector(1, 0);
    private static final List<ChatMessage> TALK = List.of(ChatMessage.of(MessageRole.USER, "오늘 산책하고 왔어"));

    @Autowired
    private ConversationContextLoader conversationContextLoader;

    @BeforeEach
    void prepareReplies() {
        AI.replyTo("/embeddings", 200, FakeAiReplies.embedding(EMBEDDING));
        AI.replyTo("/responses", 200, FakeAiReplies.completed("""
                {"turn_cue":"story","tone_guidance":"","evidence":"","follow_up_questions":[]}"""));
    }

    @Test
    void 관련_기억과_누적_요약과_말_분석을_함께_모은다() {
        // given
        saveMemory(userId, "산책을 좋아한다", EMBEDDING);
        saveChatSummary(userId, "요즘 저녁마다 걷는다");

        // when
        ConversationContext context = conversationContextLoader.load(userId, TALK, List.of());

        // then
        assertThat(context.getMemories()).extracting(RelatedMemory::getSummary).containsExactly("산책을 좋아한다");
        assertThat(context.getChatSummary()).isEqualTo("요즘 저녁마다 걷는다");
        assertThat(context.getAnalysis().getTurnCue()).contains(TurnCue.STORY);
    }

    @Test
    void 다른_회원의_기억과_요약은_넣지_않는다() {
        // given
        saveMemory(otherUserId, "다른 회원의 기억", EMBEDDING);
        saveChatSummary(otherUserId, "다른 회원의 요약");

        // when
        ConversationContext context = conversationContextLoader.load(userId, TALK, List.of());

        // then
        assertThat(context.getMemories()).isEmpty();
        assertThat(context.getChatSummary()).isEmpty();
    }

    @Test
    void 여러_번_찾은_기억도_한_번씩_다섯_개까지만_넣는다() {
        // given
        for (int i = 1; i <= 6; i++) {
            saveMemory(userId, "비슷한 기억 " + i, FakeAiReplies.vector(1, i * 0.1f));
        }
        AI.replyTo("/responses", 200, FakeAiReplies.completed("""
                {"tone_guidance":"","evidence":"","follow_up_questions":["산책 취향","산책한 곳"]}"""));

        // when
        ConversationContext context = conversationContextLoader.load(userId, TALK, List.of());

        // then
        assertThat(context.getMemories()).hasSize(5).doesNotHaveDuplicates();
    }

    @Test
    void 말_분석에_실패해도_기억은_넣는다() {
        // given
        saveMemory(userId, "산책을 좋아한다", EMBEDDING);
        AI.replyTo("/responses", 400, "{}");

        // when
        ConversationContext context = conversationContextLoader.load(userId, TALK, List.of());

        // then
        assertThat(context.getMemories()).hasSize(1);
        assertThat(context.getAnalysis().getTurnCue()).isEmpty();
    }

    @Test
    void 기억을_찾지_못하면_답을_만들지_않도록_알린다() {
        // given
        AI.replyTo("/embeddings", 400, "{}");

        // when / then
        assertThatThrownBy(() -> conversationContextLoader.load(userId, TALK, List.of()))
                .extracting("errorCode").isEqualTo(ErrorCode.CONTEXT_UNAVAILABLE);
    }

    @Test
    void 동의가_없으면_AI에_보내지_않고_알린다() {
        // given
        withdrawConsent();

        // when / then
        assertThatThrownBy(() -> conversationContextLoader.load(userId, TALK, List.of()))
                .extracting("errorCode").isEqualTo(ErrorCode.CONTEXT_UNAVAILABLE);
        assertThat(AI.received()).isEmpty();
    }

    @Test
    void 가벼운_인사에는_지난_이야기를_찾지_않는다() {
        // given
        saveMemory(userId, "산책을 좋아한다", EMBEDDING);
        saveChatSummary(userId, "요즘 저녁마다 걷는다");
        List<ChatMessage> greeting = List.of(ChatMessage.of(MessageRole.USER, "안녕"));

        // when
        ConversationContext context = conversationContextLoader.load(userId, greeting, List.of());

        // then
        assertThat(context.getMemories()).isEmpty();
        assertThat(context.getChatSummary()).isEmpty();
        assertThat(AI.received()).isEmpty();
    }

    @Test
    void 회원이_아직_말하지_않았으면_아무것도_모으지_않는다() {
        // given
        List<ChatMessage> messages = List.of(ChatMessage.of(MessageRole.ASSISTANT, "왔어?"));

        // when
        ConversationContext context = conversationContextLoader.load(userId, messages, List.of());

        // then
        assertThat(context).isEqualTo(ConversationContext.empty());
        assertThat(AI.received()).isEmpty();
    }

    @Test
    void 아직_저장되지_않은_말과_방금_한_말의_선호도_바로_지킨다() {
        // given
        List<ChatMessage> messages = List.of(ChatMessage.of(MessageRole.USER, "존댓말 쓰지 마"));
        List<PendingTurnRequest> pendingTurns = List.of(PendingTurnRequest.of(UUID.randomUUID(), "앞으론 먼저 추천해 줘.", NOW));

        // when
        ConversationContext context = conversationContextLoader.load(userId, messages, pendingTurns);

        // then
        assertThat(context.getPreferences().find(PreferenceKey.SPEECH)).contains(PreferenceValue.CASUAL);
        assertThat(context.getPreferences().find(PreferenceKey.SUGGESTIONS)).contains(PreferenceValue.WELCOME);
    }

    @Test
    void 자료를_모으는_동안_기억이_바뀌었으면_먼저_찾은_기억은_버린다() {
        // given: AI가 답하는 사이에 요약이 새로 만들어진다
        saveMemory(userId, "산책을 좋아한다", EMBEDDING);
        AI.beforeReply(() -> saveChatSummary(userId, "새로 만든 요약"));

        // when
        ConversationContext context = conversationContextLoader.load(userId, TALK, List.of());

        // then
        assertThat(context.getMemories()).isEmpty();
        assertThat(context.getChatSummary()).isEqualTo("새로 만든 요약");
    }

    private void saveChatSummary(UUID owner, String summary) {
        EncryptedField encrypted = cipherOf(owner).encryptSummary(SummaryTable.CHAT_CONTEXT_STATE, summary);
        ADMIN.sql("""
                insert into public.chat_context_state (user_id, summary, revision, summary_key_version)
                values (:u, :s, 1, :v)
                on conflict (user_id) do update set summary = excluded.summary, summary_key_version = excluded.summary_key_version""")
                .param("u", owner).param("s", encrypted.getValue()).param("v", encrypted.getKeyVersion()).update();
    }
}
