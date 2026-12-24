package ur.here.common.config;

import tools.jackson.databind.json.JsonMapper;

/** 서버가 요청 본문을 읽을 때와 같은 설정의 JsonMapper */
public final class TestJsonMappers {

    private TestJsonMappers() {
    }

    public static JsonMapper requestMapper() {
        JsonMapper.Builder builder = JsonMapper.builder();
        new JsonConfig().strictJsonTypes().customize(builder);
        return builder.build();
    }
}
