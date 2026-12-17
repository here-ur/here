package ur.here.voice.controller.port;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import ur.here.voice.domain.dto.CallCheckResult;
import ur.here.voice.domain.dto.WatchTargetResult;

/**
 * 음성 통화 감시. 감시자의 각 단계(맡기, 살아 있음, 시작 확인, 종료 확인, 실패)를 처리한다.
 */
public interface VoiceWatchService {

    /** 지켜보는 감시자가 없는 열린 통화를 맡는다. 다른 스케줄러가 맡은 통화는 건너뛴다 */
    List<WatchTargetResult> claimUnwatched(int limit);

    /** 살아 있음을 기록하고, 통화를 계속 지킬지·끊을지 알려 준다 */
    CallCheckResult heartbeat(UUID watchId, UUID callId);

    /** OpenAI가 통화 시작을 알렸다: 이번 달·오늘 남은 한도로 마감을 다시 정한다 */
    CallCheckResult confirmStarted(UUID watchId, UUID callId);

    /** OpenAI가 통화가 닫혔다고 알렸다: 사용 시간을 남기고 감시를 끝낸다. 같은 알림을 두 번 받아도 안전하다 */
    boolean confirmClosed(UUID watchId, UUID callId, BigDecimal usageSeconds);

    /** 통화가 닫힌 걸 확인하지 못했다. 통화는 '끊는 중'으로 남겨 다음 감시자가 다시 끊게 하고, 이 감시는 끝낸다 */
    void fail(UUID watchId, UUID callId);

    /** 끝난 통화의 오래된 감시 기록을 지운다. 지운 개수를 돌려준다 */
    int deleteOldWatches();
}
