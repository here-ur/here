package ur.here.chat.service.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ur.here.chat.domain.ChatMessage;
import ur.here.chat.domain.context.AnalyzedTurn;
import ur.here.chat.domain.context.TurnAnalysis;
import ur.here.chat.domain.context.TurnCue;
import ur.here.common.ai.FakeAiReplies;
import ur.here.common.ai.FakeAiServer;
import ur.here.common.ai.TestAiClients;
import ur.here.memory.domain.enums.MessageRole;

class TurnAnalyzerTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final FakeAiServer server = FakeAiServer.start();
    private final TurnAnalyzer analyzer = new TurnAnalyzer(TestAiClients.against(server), jsonMapper);

    @AfterEach
    void stop() {
        server.close();
    }

    @Test
    void 최근_대화를_보내_어떤_말인지_묻는다() {
        // given
        server.reply(200, FakeAiReplies.completed("""
                {"turn_cue":"story","tone_guidance":"편하게","evidence":"친구를 만났어","follow_up_questions":["친구 이야기"]}"""));

        // when
        TurnAnalysis analysis = analyzer.analyze(List.of(ChatMessage.of(MessageRole.USER, "친구를 만났어")), TIMEOUT);

        // then
        assertThat(analysis.getTurnCue()).contains(TurnCue.STORY);
        assertThat(analysis.getFollowUpQuestions()).containsExactly("친구 이야기");
        JsonNode body = jsonMapper.readTree(server.received().getFirst().getBody());
        assertThat(body.path("input").get(0).path("content").asString())
                .isEqualTo("{\"messages\":[{\"role\":\"user\",\"content\":\"친구를 만났어\"}]}");
        assertThat(body.path("reasoning").path("effort").asString()).isEqualTo("none");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"evidence\":\"\",\"follow_up_questions\":[]}",
            "{\"tone_guidance\":\"\",\"follow_up_questions\":[]}",
            "{\"tone_guidance\":\"\",\"evidence\":\"\"}",
            "{\"tone_guidance\":\"\",\"evidence\":\"\",\"follow_up_questions\":[\"가\",\"나\",\"다\"]}",
            "{\"tone_guidance\":\"\",\"evidence\":\"\",\"follow_up_questions\":[\" \"]}",
            "{\"tone_guidance\":\"\",\"evidence\":\"\",\"follow_up_questions\":[1]}"
    })
    void 형식이_다른_답은_쓰지_않는다(String answerJson) {
        // given
        JsonNode answer = jsonMapper.readTree(answerJson);

        // when / then
        assertThatThrownBy(() -> TurnAnalyzer.readAnswer(answer)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 모르는_신호와_분위기는_없는_것으로_본다() {
        // given
        JsonNode answer = jsonMapper.readTree("""
                {"turn_cue":"엉뚱","turn_style":"엉뚱","tone_guidance":"","evidence":"","follow_up_questions":[]}""");

        // when
        AnalyzedTurn analyzedTurn = TurnAnalyzer.readAnswer(answer);

        // then
        assertThat(analyzedTurn.getTurnCue()).isEmpty();
        assertThat(analyzedTurn.getStyle()).isEmpty();
    }

    @Test
    void 분석_지시문을_고치면_버전도_올려야_한다() throws Exception {
        // given: turn-analysis-v1 지시문(Next와 같은 문장)의 지문
        String v1Fingerprint = "558ab4386141ab3cbd7a8a2329432c3ec8f748aec89b5cac66165ba7e2446368";
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(TurnAnalyzer.INSTRUCTIONS.getBytes(StandardCharsets.UTF_8));
        String fingerprint = HexFormat.of().formatHex(digest);

        // when / then
        assertThat(TurnAnalyzer.PROMPT_VERSION).isEqualTo("turn-analysis-v1");
        assertThat(fingerprint)
                .as("prompts/turn-analysis.md가 바뀌었어요. TurnAnalyzer.PROMPT_VERSION을 올리고 이 테스트의 지문을 바꿔 주세요")
                .isEqualTo(v1Fingerprint);
    }
}
