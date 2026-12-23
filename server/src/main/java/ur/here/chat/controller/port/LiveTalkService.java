package ur.here.chat.controller.port;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import ur.here.chat.domain.ChatMessage;
import ur.here.chat.domain.live.LiveStartup;
import ur.here.chat.domain.reply.ReplyRequest;
import ur.here.chat.domain.reply.ReplyResult;
import ur.here.memory.domain.dto.PendingTurnRequest;
import ur.here.voice.domain.dto.StartedCallResult;

/**
 * 음성 통화를 돕는 일: 통화 시작(/api/live), 통화 중 맥락(/context), 위임한 답(/delegate).
 * 목소리는 앱과 OpenAI가 직접 주고받고, 서버는 연결과 보조만 한다.
 */
public interface LiveTalkService {

    /** 통화 시작 전 요청 한도 확인과 맥락(기억·최근 대화) 읽기. 한도 초과가 우선한다 */
    LiveStartup loadStartup(UUID userId);

    /** 지시문·첫인사를 만들어 OpenAI에 통화를 만들고, 감시자가 붙은 뒤 돌려준다 */
    StartedCallResult startCall(UUID userId, UUID callId, LiveStartup startup, String sdpOffer,
            Optional<Integer> dataChannelId);

    /** 이번 말에 참고할 맥락. 모으는 사이 동의를 철회했으면 내보내지 않는다 */
    Map<String, Object> findTurnContext(UUID userId, List<ChatMessage> messages, List<PendingTurnRequest> pendingTurns);

    /** 음성 모델이 위임(delegation)한 답 */
    ReplyResult delegate(ReplyRequest replyRequest);
}
