package ur.here.common.ai;

import java.time.Clock;
import tools.jackson.databind.json.JsonMapper;

/**
 * 가짜 AI 서버에 붙는 테스트용 AI 호출.
 */
public final class TestAiClients {

    private TestAiClients() {
    }

    public static AiClient against(FakeAiServer server) {
        AiProperties properties = new AiProperties("test-key", server.baseUrl(), "openai/gpt-6-luna", "chat-model");
        JsonMapper jsonMapper = JsonMapper.builder().build();
        return new RunyourAiClient(properties, jsonMapper, Clock.systemUTC());
    }

    /** 키가 없는 AI 호출(부르면 실패) */
    public static AiClient withoutKey() {
        AiProperties properties = new AiProperties("", "http://127.0.0.1:1/v1", "openai/gpt-6-luna", "chat-model");
        JsonMapper jsonMapper = JsonMapper.builder().build();
        return new RunyourAiClient(properties, jsonMapper, Clock.systemUTC());
    }
}
