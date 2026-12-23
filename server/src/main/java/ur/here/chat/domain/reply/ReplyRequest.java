package ur.here.chat.domain.reply;

import java.util.List;
import java.util.UUID;
import lombok.Builder;
import lombok.Getter;
import ur.here.chat.domain.ActiveTalk;
import ur.here.chat.domain.ConversationMode;
import ur.here.memory.domain.dto.PendingTurnRequest;

/**
 * 고양이의 답을 만드는 데 필요한 것. 대화 내용이 있어 toString을 만들지 않는다.
 */
@Getter
@Builder
public final class ReplyRequest {

    private final UUID userId;
    private final ConversationMode mode;
    private final ActiveTalk activeTalk;
    /** 아직 저장되지 않은 회원의 말. 음성에서만 온다 */
    @Builder.Default
    private final List<PendingTurnRequest> pendingTurns = List.of();
}
