package ur.here.common.infrastructure;

import java.time.Clock;
import tools.jackson.databind.json.JsonMapper;
import ur.here.common.config.AiProperties;
import ur.here.common.service.port.AiClient;

/**
 * 가짜 AI 서버에 붙는 테스트용 AI 호출.
 */
public final class TestAiClients {

    private TestAiClients() {
    }

    public static AiClient against(FakeAiServer server) {
        AiProperties properties = new AiProperties("test-key", server.baseUrl(), "openai/gpt-6-luna");
        JsonMapper jsonMapper = JsonMapper.builder().build();
        return new RunyourAiClient(properties, jsonMapper, Clock.systemUTC());
    }
}
