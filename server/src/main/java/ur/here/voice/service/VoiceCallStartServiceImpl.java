package ur.here.voice.service;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.voice.controller.port.VoiceCallStartService;
import ur.here.voice.controller.port.VoiceWatchService;
import ur.here.voice.domain.dto.LiveSessionRequest;
import ur.here.voice.domain.dto.LiveSessionResult;
import ur.here.voice.domain.dto.StartedCallResult;
import ur.here.voice.domain.enums.LiveRefusalReason;
import ur.here.voice.service.port.LiveSessionClient;
import ur.here.voice.service.port.LiveSessionRefusedException;

/**
 * 음성 통화를 시작한다: 예약(생성 중) → OpenAI 세션 생성 → 감시자 붙이기.
 *
 * <p>감시자가 붙어야 한도에서 끊을 수 있으므로, 붙은 것을 확인하기 전에는 통화를 내주지 않는다.
 * 중간에 실패하면 만들어진 통화를 끊는다. 끊긴 것을 확인하지 못하면 예약을 해제하지 않는다
 * (통화가 살아 있는데 새 통화까지 열리면 요금이 이중으로 나간다).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VoiceCallStartServiceImpl implements VoiceCallStartService {

    private static final int PREPARE_ATTEMPTS = 2;
    private static final Duration WATCH_CHECK_EVERY = Duration.ofMillis(250);

    private final VoiceCallStartStore voiceCallStartStore;
    private final VoiceWatchService voiceWatchService;
    private final VoiceWatchLauncher voiceWatchLauncher;
    private final LiveSessionClient liveSessionClient;
    private final LiveSessionCloser liveSessionCloser;
    private final VoiceWatchProperties voiceWatchProperties;

    /** 통화를 시작한다. 트랜잭션은 단계마다 VoiceCallStartStore가 따로 연다 */
    @Override
    public StartedCallResult start(UUID userId, UUID callId, LiveSessionRequest sessionRequest) {
        requireReady();
        try {
            voiceCallStartStore.beginCreation(userId, callId);
            LiveSessionResult session = createSession(callId, sessionRequest);
            return openCall(userId, callId, session);
        } catch (LiveSessionRefusedException e) {
            ErrorCode errorCode = errorCodeOf(e);
            throw new BusinessException(errorCode, e);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.VOICE_CONTROL_UNAVAILABLE);
        }
    }

    /** 감시자를 띄울 수 없으면 한도에서 끊지 못하므로 통화를 만들지 않는다 */
    private void requireReady() {
        if (!voiceWatchProperties.isEnabled() || !liveSessionClient.isConfigured()) {
            log.warn("[음성 연결] 음성 감시나 OpenAI 키가 꺼져 있어 통화를 만들지 않음");
            throw new BusinessException(ErrorCode.VOICE_CONTROL_UNAVAILABLE);
        }
        if (voiceWatchLauncher.room() <= 0) {
            log.warn("[음성 연결] 동시 감시 한도라 통화를 만들지 않음");
            throw new BusinessException(ErrorCode.VOICE_CONTROL_UNAVAILABLE);
        }
    }

    private LiveSessionResult createSession(UUID callId, LiveSessionRequest sessionRequest) {
        try {
            return liveSessionClient.create(sessionRequest);
        } catch (LiveSessionRefusedException e) {
            if (e.isCertainlyNotCreated()) {
                releaseSeat(callId);
            }
            throw e;
        }
    }

    private void releaseSeat(UUID callId) {
        try {
            voiceCallStartStore.cancelCreation(callId);
        } catch (RuntimeException e) {
            log.warn("[음성 연결] 거절된 통화의 예약 취소 실패 cause={}", BusinessException.causeOf(e));
        }
    }

    private StartedCallResult openCall(UUID userId, UUID callId, LiveSessionResult session) {
        // ID가 없으면 끊을 수도 없으니 바로 실패(뒷정리는 start의 catch)
        if (!session.hasValidId()) {
            throw new IllegalStateException("live session id is invalid");
        }
        try {
            if (!session.hasValidAnswer()) {
                throw new IllegalStateException("live session answer is invalid");
            }
            // 여기부터 OpenAI 세션이 살아 있으므로 실패하면 반드시 끊는다
            Instant deadlineAt = prepare(callId, session.getSessionId());
            // 생성하는 동안 회원이 종료를 눌렀으면 이어 가지 않는다
            if (voiceCallStartStore.isCloseRequested(userId, callId)) {
                throw new IllegalStateException("call was closed while connecting");
            }
            // 감시자가 붙어야 한도에서 끊을 수 있으므로, 붙은 걸 확인한 뒤에만 앱에 돌려준다
            voiceWatchService.claim(callId).ifPresent(voiceWatchLauncher::launch);
            awaitWatcher(callId);
            return StartedCallResult.of(session, deadlineAt);
        } catch (RuntimeException e) {
            closeFailedCall(callId, session.getSessionId());
            throw e;
        }
    }

    /** 요금이 나가기 시작한 통화라 DB가 잠깐 실패하면 한 번 더 시도한다(멱등) */
    private Instant prepare(UUID callId, String sessionId) {
        RuntimeException lastFailure = null;
        for (int attempt = 0; attempt < PREPARE_ATTEMPTS; attempt++) {
            try {
                return voiceCallStartStore.prepare(callId, sessionId);
            } catch (RuntimeException e) {
                lastFailure = e;
            }
        }
        throw lastFailure;
    }

    private void awaitWatcher(UUID callId) {
        Duration attachWait = voiceWatchProperties.getAttachWait();
        long endNanos = System.nanoTime() + attachWait.toNanos();
        while (!voiceWatchService.isAttached(callId)) {
            if (System.nanoTime() >= endNanos) {
                throw new IllegalStateException("watcher did not attach in time");
            }
            try {
                Thread.sleep(WATCH_CHECK_EVERY);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted", e);
            }
        }
    }

    /** 만들어진 통화를 끊는다. 끊긴 것을 확인했을 때만 예약을 해제하고, 아니면 감시자에게 넘긴다 */
    private void closeFailedCall(UUID callId, String sessionId) {
        try {
            // 종료 요청을 먼저 남겨 두면 여기서 못 끊어도 감시자가 끊는다
            voiceCallStartStore.requestClose(callId);
        } catch (RuntimeException e) {
            log.warn("[음성 연결] 실패한 통화의 종료 요청을 남기지 못함 cause={}", BusinessException.causeOf(e));
        }
        // 닫힘을 확인하지 못하면 예약을 해제하지 않는다(요금 보호)
        if (!liveSessionCloser.close(sessionId)) {
            log.error("[음성 연결] 실패한 통화가 OpenAI에서 끊겼는지 확인하지 못함(요금이 나갈 수 있음)");
            return;
        }
        // 닫힌 것을 확인했으면 준비 전에 실패했어도 예약을 해제한다(생성 중이면 취소로 남음)
        try {
            voiceCallStartStore.finish(callId);
        } catch (RuntimeException e) {
            log.warn("[음성 연결] 끊긴 통화를 마무리하지 못함 cause={}", BusinessException.causeOf(e));
        }
    }

    private static ErrorCode errorCodeOf(LiveSessionRefusedException e) {
        boolean tooManyRequests = e.isTooManyRequests();
        if (e.getReason() == LiveRefusalReason.QUOTA) {
            return tooManyRequests ? ErrorCode.VOICE_PROVIDER_QUOTA : ErrorCode.VOICE_PROVIDER_BILLING;
        }
        return tooManyRequests ? ErrorCode.VOICE_PROVIDER_BUSY : ErrorCode.VOICE_PROVIDER_UNAVAILABLE;
    }
}
