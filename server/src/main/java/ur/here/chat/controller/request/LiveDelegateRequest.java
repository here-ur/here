package ur.here.chat.controller.request;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import java.time.Instant;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.domain.dto.PendingTurnRequest;

/** 음성 모델이 위임(delegation)한 답의 요청 */
@Getter
@NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
public class LiveDelegateRequest extends TalkRequest {

    @JsonSetter(nulls = Nulls.FAIL)
    private List<PendingTurn> pendingPreferenceTurns;

    /** 아직 서버에 저장되지 않은 회원의 말 */
    public List<PendingTurnRequest> toPendingTurns(Instant now) {
        try {
            return PendingTurn.toRequests(pendingPreferenceTurns, now);
        } catch (BusinessException e) {
            throw failure(ErrorCode.INVALID_CHAT_REQUEST);
        }
    }
}
