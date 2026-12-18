package ur.here.common.config;

import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * AI 호출(Runyour) 설정. 키는 홈서버 비밀값 파일(here.ai.api-key)로만 받는다.
 * 없어도 서버는 뜨고, AI가 필요한 기능을 처음 쓸 때 실패한다.
 */
@Getter
@ConfigurationProperties("here.ai")
public class AiProperties {

    private static final String DEFAULT_BASE_URL = "https://api.runyour.ai/v1";
    private static final String DEFAULT_SUMMARY_MODEL = "openai/gpt-6-luna";

    private final String apiKey;
    private final String baseUrl;
    /** 요약·분석 모델(Next의 MEMORY_SUMMARY_MODEL). 채팅 모델과 따로 둔다 */
    private final String summaryModel;

    public AiProperties(String apiKey, String baseUrl, String summaryModel) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.baseUrl = isBlank(baseUrl) ? DEFAULT_BASE_URL : baseUrl.trim();
        this.summaryModel = isBlank(summaryModel) ? DEFAULT_SUMMARY_MODEL : summaryModel.trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
