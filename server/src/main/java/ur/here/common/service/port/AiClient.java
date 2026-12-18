package ur.here.common.service.port;

import java.time.Duration;
import tools.jackson.databind.JsonNode;
import ur.here.common.domain.StructuredRequest;

/**
 * AI 호출(Runyour). 요약·분석은 JSON 스키마에 맞는 답으로, 검색용 숫자는 임베딩으로 받는다.
 * 키, 보낸 원문, 받은 내용은 로그에 남기지 않는다.
 */
public interface AiClient {

    /** 임베딩 차원(DB의 vector 열과 같아야 함) */
    int EMBEDDING_DIMENSIONS = 1536;

    /** JSON 스키마에 맞는 답을 받는다. timeout 안에 끝나지 않으면 실패한다 */
    JsonNode structuredResponse(StructuredRequest request, Duration timeout);

    /** 텍스트를 검색용 숫자 배열(1536차원)로 바꾼다 */
    float[] embedding(String text, Duration timeout);

    /** 요약·분석에 쓰는 모델 이름(저장 기록용) */
    String summaryModel();
}
