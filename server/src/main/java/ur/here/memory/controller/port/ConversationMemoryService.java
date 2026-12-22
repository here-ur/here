package ur.here.memory.controller.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ur.here.memory.domain.dto.CandidateBatchResult;
import ur.here.memory.domain.dto.SummaryJobResult;

/**
 * 대화 요약 작업의 DB 단계(요약 시작, 저장, 실패). AI 호출은 이 단계들 사이에서 트랜잭션 밖으로 한다(AI를 기다리는 동안 잠금을 잡지 않게).
 */
public interface ConversationMemoryService {

    /** 시도를 다 쓰고 멈춘 처리 중 행을 실패로 정리한다. 정리한 수를 돌려준다 */
    int failStuck();

    /** 지금 요약할 차례인 묶음을 오래 기다린 순서로 limit개(이관 전과 같은 결과) */
    List<CandidateBatchResult> findDueBatches(int limit);

    /** 묶음 하나의 요약을 시작한다("처리 중"으로 표시, 2분 유효). 그새 차례가 아니게 됐으면 비어 있다 */
    Optional<SummaryJobResult> claim(UUID userId, UUID batchId);

    /** 요약과 임베딩을 저장한다. 처리 제한 시간(2분)이 지났거나 그새 다른 곳이 다시 시작했거나 동의가 철회됐으면 버리고 false */
    boolean complete(SummaryJobResult jobResult, String summary, float[] embedding, String summaryModel, String promptVersion);

    /** 요약하지 못했다. 때가 되면 다시 시도한다 */
    void fail(SummaryJobResult jobResult);
}
