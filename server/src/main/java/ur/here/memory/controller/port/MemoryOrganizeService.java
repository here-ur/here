package ur.here.memory.controller.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ur.here.memory.domain.MemoryOrganizePlan;
import ur.here.memory.domain.dto.MemoryOrganizeJobResult;

/**
 * 기억 정리의 DB 단계(정리 시작, 저장, 실패). AI 호출은 이 단계들 사이에서 트랜잭션 밖으로 한다.
 */
public interface MemoryOrganizeService {

    /** 보관 기간(7일)이 끝난 작업 기록을 지운다. 지운 수를 돌려준다 */
    int deleteOldRuns();

    /** 지금 정리할 회원을 회원 ID 순으로 limit명: 정리할 거리가 있고, 진행 중인 정리가 없고, 오늘 실패가 3번 미만 */
    List<UUID> findDueMembers(int limit);

    /** 회원 한 명의 새벽 정리를 시작한다(처리 제한 2분). 그새 차례가 아니게 됐으면 비어 있다 */
    Optional<MemoryOrganizeJobResult> claim(UUID userId);

    /**
     * 정리 계획을 저장한다(합치기, 버리기, 대화 요약 다시 쓰기, 본 것 표시). 처리 제한 시간이 지났거나,
     * 그사이 동의 철회·대화 요약 버전 변경·기억 변경·대화 묶음 삭제가 있었으면 통째로 버리고 false
     */
    boolean complete(MemoryOrganizeJobResult jobResult, MemoryOrganizePlan plan, String summaryModel, String promptVersion);

    /** 정리하지 못했다(오늘 실패 횟수에 들어감) */
    void fail(MemoryOrganizeJobResult jobResult);
}
