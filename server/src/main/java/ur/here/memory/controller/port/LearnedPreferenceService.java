package ur.here.memory.controller.port;

import java.util.List;
import java.util.UUID;
import ur.here.memory.domain.LearnedPreferences;
import ur.here.memory.domain.dto.MessageRequest;
import ur.here.memory.domain.dto.PendingTurnRequest;

/**
 * 대화에서 배운 선호(들어 주기·조언, 먼저 제안하기, 말투, 호칭, 농담). 근거는 회원이 직접 한 말뿐이다.
 */
public interface LearnedPreferenceService {

    /** 방금 저장한 대화에서 선호를 배운다. 대화 저장과 같은 트랜잭션에서, 회원 락을 잡은 뒤에 부른다 */
    void learnFrom(UUID userId, List<MessageRequest> messages);

    /** 회원의 지금 선호. 방금 말했지만 아직 저장되지 않은 말(pendingTurns)도 반영한다 */
    LearnedPreferences findPreferences(UUID userId, List<PendingTurnRequest> pendingTurns);

    /** 지운 기억과 합치기로 이어진 대화에서 배운 선호의 값을 지운다. 회원 락을 잡은 뒤에 부른다 */
    void forgetLearnedWith(UUID userId, UUID memoryId);

    /** 회원의 선호를 모두 지운다(동의 철회) */
    void deletePreferences(UUID userId);
}
