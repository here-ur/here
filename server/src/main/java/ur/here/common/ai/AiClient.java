package ur.here.common.ai;

import java.time.Duration;
import tools.jackson.databind.JsonNode;

/**
 * AI 호출(Runyour). 요약·분석은 JSON 스키마에 맞는 답으로, 검색용 숫자는 임베딩으로 받는다.
 * 키, 보낸 원문, 받은 내용은 로그에 남기지 않는다.
 */
public interface AiClient {

    /** 임베딩 차원(DB의 vector 열과 같아야 함) */
    int EMBEDDING_DIMENSIONS = 1536;

    /** JSON 스키마에 맞는 답을 받는다. timeout 안에 끝나지 않으면 실패한다 */
    JsonNode structuredResponse(StructuredRequest request, Duration timeout);

    /** 대화에 이어질 답을 한 번만 요청해 받는다(제공사 응답 그대로). 글 대신 도구를 쓰겠다는 답일 수도 있다 */
    JsonNode reply(AiReplyRequest request, Duration timeout);

    /** 공개 웹을 검색해 정리한 답을 받는다(제공사 응답 그대로). 검색어 말고는 아무것도 보내지 않는다 */
    JsonNode webSearch(String instructions, String query, Duration timeout);

    /** 텍스트를 검색용 숫자 배열(1536차원)로 바꾼다 */
    float[] embedding(String text, Duration timeout);

    /** 키가 있는지. 없으면 작업을 선점하지 않는다(선점한 뒤 실패하면 시도 횟수만 쓰므로) */
    boolean isConfigured();

    /** 요약·분석에 쓰는 모델 이름(저장 기록용) */
    String summaryModel();
}
