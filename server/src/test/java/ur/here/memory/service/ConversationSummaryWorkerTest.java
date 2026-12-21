package ur.here.memory.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import ur.here.common.ai.FakeAiServer;
import ur.here.common.ai.TestAiClients;
import ur.here.common.crypto.TestCiphers;
import ur.here.common.ai.AiClient;
import ur.here.memory.fake.FakeConversationMemoryService;

class ConversationSummaryWorkerTest {

    @Test
    void AI_키가_없으면_아무_묶음도_요약을_시작하지_않는다() {
        // given: 키 없이 켜짐(시작하면 시도 횟수만 쓰게 됨)
        AiClient noKey = TestAiClients.withoutKey();
        FakeConversationMemoryService service = new FakeConversationMemoryService();
        ConversationSummaryWorker worker = new ConversationSummaryWorker(service, noKey, TestCiphers.vectorKeys(),
                JsonMapper.builder().build(), Clock.systemUTC());

        // when
        worker.run();

        // then
        assertThat(service.calls()).isEmpty();
    }

    @Test
    void 암호화_키가_없으면_아무_묶음도_요약을_시작하지_않는다() {
        // given: AI 키는 있지만 암호화 키 없이 켜짐(원문을 풀다 실패해 시도 횟수만 쓰게 됨)
        try (FakeAiServer server = FakeAiServer.start()) {
            AiClient client = TestAiClients.against(server);
            FakeConversationMemoryService service = new FakeConversationMemoryService();
            ConversationSummaryWorker worker = new ConversationSummaryWorker(service, client, TestCiphers.withoutKeys(),
                    JsonMapper.builder().build(), Clock.systemUTC());

            // when
            worker.run();

            // then
            assertThat(service.calls()).isEmpty();
        }
    }

    @Test
    void 키가_모두_있으면_멈춘_행_정리부터_한다() {
        // given
        try (FakeAiServer server = FakeAiServer.start()) {
            AiClient client = TestAiClients.against(server);
            FakeConversationMemoryService service = new FakeConversationMemoryService();
            ConversationSummaryWorker worker = new ConversationSummaryWorker(service, client, TestCiphers.vectorKeys(),
                    JsonMapper.builder().build(), Clock.systemUTC());

            // when
            worker.run();

            // then
            assertThat(service.calls()).containsExactly("failStuck", "findCandidateBatches");
        }
    }

    @Test
    void 요약_지시문을_고치면_버전도_올려야_한다() throws Exception {
        // given: conversation-v1 지시문(Next와 같은 문장)의 지문
        String v1Fingerprint = "7d7d68b55dc2db54ed4df35100fb05fba9934ef3f8baa47390a44e6ef87c943e";
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(ConversationSummaryWorker.INSTRUCTIONS.getBytes(StandardCharsets.UTF_8));
        String fingerprint = HexFormat.of().formatHex(digest);

        // when / then: 지시문 파일이 바뀌었으면 PROMPT_VERSION을 올리고 이 지문도 새 값으로 바꾼다
        assertThat(ConversationSummaryWorker.PROMPT_VERSION).isEqualTo("conversation-v1");
        assertThat(fingerprint)
                .as("prompts/conversation-summary.md가 바뀌었어요. ConversationSummaryWorker.PROMPT_VERSION을 올리고 이 테스트의 지문을 바꿔 주세요")
                .isEqualTo(v1Fingerprint);
    }
}
