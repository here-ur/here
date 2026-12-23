package ur.here.voice.infrastructure;

import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 음성 통화(OpenAI) 설정. 키는 홈서버 비밀값 파일(here.openai.api-key)로만 받는다.
 */
@Getter
@ConfigurationProperties("here.openai")
class OpenAiProperties {

    private static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";
    private static final String DEFAULT_LIVE_MODEL = "gpt-live-1";
    private static final String DEFAULT_LIVE_VOICE = "noeul";

    private final String apiKey;
    private final String baseUrl;
    private final String liveModel;
    private final String liveVoice;

    OpenAiProperties(String apiKey, String baseUrl, String liveModel, String liveVoice) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.baseUrl = isBlank(baseUrl) ? DEFAULT_BASE_URL : baseUrl.trim();
        this.liveModel = isBlank(liveModel) ? DEFAULT_LIVE_MODEL : liveModel.trim();
        this.liveVoice = isBlank(liveVoice) ? DEFAULT_LIVE_VOICE : liveVoice.trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
