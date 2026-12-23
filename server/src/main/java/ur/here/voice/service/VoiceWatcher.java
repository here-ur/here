package ur.here.voice.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ur.here.common.scheduling.SerialScheduler;
import ur.here.voice.controller.port.VoiceWatchService;
import ur.here.voice.domain.dto.CallCheckResult;
import ur.here.voice.domain.dto.WatchTargetResult;
import ur.here.voice.service.port.LiveSessionObserver;
import ur.here.common.exception.BusinessException;

/**
 * 통화 하나를 끝까지 지키는 감시자. OpenAI에 지켜보기 전용으로 붙어서
 * 마감·종료 요청·탈퇴 때 통화를 끊고, 닫힌 걸 확인하면 사용 시간을 남긴다.
 * 끊는 걸 확인하지 못하면 통화를 '끊는 중'으로 남겨 다음 감시자가 다시 끊게 한다(요금 보호).
 *
 * <p>단계는 앞으로만 간다: WATCHING(지키는 중) → CLOSING(끊어 달라고 보내는 중) → SETTLING(닫힌 걸 기록하는 중) → ENDED.
 * 모든 이벤트·타이머는 SerialScheduler 한 줄에서 처리되어 상태를 동시에 고치지 않는다.
 */
public final class VoiceWatcher {

    static final Duration OPEN_TIMEOUT = Duration.ofSeconds(5);
    static final Duration HEARTBEAT_EVERY = Duration.ofSeconds(4);
    static final Duration CLOSE_RETRY_EVERY = Duration.ofSeconds(2);
    static final Duration CLOSE_DRAIN = Duration.ofSeconds(8);
    static final int CLOSE_ATTEMPTS = 4;
    /** DB 저장이 실패했을 때 다시 해 보는 횟수(응답만 잃었을 수 있어 같은 요청을 한 번 더) */
    private static final int SAVE_ATTEMPTS = 2;

    private static final Logger log = LoggerFactory.getLogger(VoiceWatcher.class);

    private enum Phase { WATCHING, CLOSING, SETTLING, ENDED }

    private final WatchTargetResult target;
    private final VoiceWatchService voiceWatchService;
    private final LiveSessionObserver liveSessionObserver;
    private final SerialScheduler serialScheduler;
    private final Clock clock;
    private final Runnable onEnded;
    private final List<SerialScheduler.Cancellable> timers = new ArrayList<>();

    private Phase phase = Phase.WATCHING;
    /** OpenAI 연결이 열렸는지(끊어 달라는 요청은 열린 뒤에만 보낼 수 있다) */
    private boolean connected;
    /** 통화 시작 확인을 이미 했는지(한 번만) */
    private boolean startConfirmed;
    private int closeAttempts;
    private LiveSessionObserver.Connection connection;
    private SerialScheduler.Cancellable deadlineTimer;
    private SerialScheduler.Cancellable heartbeatTimer;

    /**
     * @param onEnded 감시가 끝나면(성공·실패 모두) 한 번 불린다. 감시자 수를 세는 데 쓴다
     */
    public VoiceWatcher(WatchTargetResult target, VoiceWatchService voiceWatchService, LiveSessionObserver liveSessionObserver,
            SerialScheduler serialScheduler, Clock clock, Runnable onEnded) {
        this.target = target;
        this.voiceWatchService = voiceWatchService;
        this.liveSessionObserver = liveSessionObserver;
        this.serialScheduler = serialScheduler;
        this.clock = clock;
        this.onEnded = onEnded;
    }

    /** 감시를 시작한다: 연결 제한·마감 타이머를 걸고 OpenAI에 붙는다 */
    public void start() {
        serialScheduler.execute(() -> {
            SerialScheduler.Cancellable openTimeout = serialScheduler.schedule(OPEN_TIMEOUT, this::failIfNotConnected);
            timers.add(openTimeout);
            scheduleDeadline(target.getDeadlineAt());
            try {
                connection = liveSessionObserver.attach(target.getProviderSessionId(), new Events());
            } catch (RuntimeException e) {
                fail("attach_failed");
            }
        });
    }

    /** OpenAI 연결에서 오는 알림. 모두 실행기 한 줄로 넘겨 차례로 처리한다 */
    private final class Events implements LiveSessionObserver.Listener {

        /** OpenAI 연결이 열렸다 */
        @Override
        public void onOpen() {
            serialScheduler.execute(VoiceWatcher.this::opened);
        }

        /** OpenAI 이벤트(시작·종료·오류)가 왔다 */
        @Override
        public void onEvent(String type, BigDecimal usageSeconds) {
            serialScheduler.execute(() -> event(type, usageSeconds));
        }

        /** 연결 오류가 났다 */
        @Override
        public void onError() {
            serialScheduler.execute(() -> connectionLost("socket_error"));
        }

        /** 연결이 닫혔다 */
        @Override
        public void onClosed() {
            serialScheduler.execute(() -> connectionLost("socket_closed"));
        }
    }

    /** 연결 제한 시간이 지났는데 아직 안 붙었으면 실패 */
    private void failIfNotConnected() {
        if (!connected) {
            fail("open_timeout");
        }
    }

    /** 연결이 끊기면 실패(닫힌 걸 기록하는 중이면 정상이라 무시) */
    private void connectionLost(String reason) {
        // 닫힌 걸 기록하는 중이면 연결이 끊기는 게 정상이다
        if (phase != Phase.SETTLING) {
            fail(reason);
        }
    }

    /** 연결됨: 끊어야 하면 바로 끊고, 아니면 하트비트를 시작한다 */
    private void opened() {
        if (phase == Phase.ENDED) {
            return;
        }
        connected = true;
        if (phase == Phase.CLOSING) {
            // 열리기 전에 끊기로 정했다면 이제 보낸다
            sendClose();
            return;
        }
        if (target.isCloseDue()) {
            requestClose();
            return;
        }
        beat();
        heartbeatTimer = serialScheduler.repeat(HEARTBEAT_EVERY, this::beat);
        timers.add(heartbeatTimer);
    }

    /** 하트비트 한 번: 살아 있음을 남기고 끊어야 하는지 확인한다 */
    private void beat() {
        if (phase != Phase.WATCHING) {
            return;
        }
        CallCheckResult check;
        try {
            check = voiceWatchService.heartbeat(target.getWatchId(), target.getCallId());
        } catch (RuntimeException e) {
            // 지키는 중인지 확인할 수 없으면 끊는 쪽으로(요금 보호)
            requestClose();
            return;
        }
        switch (check.getStatus()) {
            case STOPPED, CALL_CLOSED -> finish();
            case OPEN -> {
                if (check.isCloseDue()) {
                    requestClose();
                }
            }
        }
    }

    /** OpenAI 이벤트를 종류별로 처리한다 */
    private void event(String type, BigDecimal usageSeconds) {
        if (phase == Phase.SETTLING || phase == Phase.ENDED) {
            return;
        }
        switch (type) {
            case "session.started" -> confirmStarted();
            case "error" -> requestClose();
            case "session.closed" -> closed(usageSeconds);
            default -> {
                // 대화 내용 이벤트 등은 무시한다(읽지도 남기지도 않음)
            }
        }
    }

    /** 통화 시작 알림: 남은 시간으로 마감을 다시 건다(실패하면 끊음) */
    private void confirmStarted() {
        if (phase != Phase.WATCHING || !target.isAwaitingStart() || startConfirmed) {
            return;
        }
        startConfirmed = true;
        for (int attempt = 0; attempt < SAVE_ATTEMPTS; attempt++) {
            try {
                CallCheckResult check = voiceWatchService.confirmStarted(target.getWatchId(), target.getCallId());
                boolean keepWatching = check.getStatus() == CallCheckResult.Status.OPEN && !check.isCloseDue();
                if (keepWatching) {
                    scheduleDeadline(check.getDeadlineAt());
                } else {
                    requestClose();
                }
                return;
            } catch (RuntimeException e) {
                // 응답을 잃었을 수 있다: 같은 확인을 한 번 더(두 번 해도 결과는 같다)
            }
        }
        requestClose();
    }

    /** 통화 닫힘 알림: 사용 시간을 기록하고 감시를 끝낸다 */
    private void closed(BigDecimal usageSeconds) {
        phase = Phase.SETTLING;
        cancelTimers();
        BigDecimal usage = validUsage(usageSeconds);
        for (int attempt = 0; attempt < SAVE_ATTEMPTS; attempt++) {
            try {
                boolean recorded = voiceWatchService.confirmClosed(target.getWatchId(), target.getCallId(), usage);
                if (recorded) {
                    finish();
                    return;
                }
            } catch (RuntimeException e) {
                // DB에 기록된 뒤 응답만 잃었을 수 있다: 한 번 더(두 번 해도 결과는 같다)
            }
        }
        fail("close_unconfirmed");
    }

    /** OpenAI가 준 사용 초가 없거나 음수면 기록하지 않는다 */
    private static BigDecimal validUsage(BigDecimal usageSeconds) {
        if (usageSeconds == null || usageSeconds.signum() < 0) {
            return null;
        }
        return usageSeconds;
    }

    /** 끊기 시작: 끊어 달라고 보내고, 재시도·대기 타이머를 건다 */
    private void requestClose() {
        if (phase != Phase.WATCHING) {
            return;
        }
        phase = Phase.CLOSING;
        cancel(heartbeatTimer);
        SerialScheduler.Cancellable drainTimeout = serialScheduler.schedule(CLOSE_DRAIN, this::failIfStillClosing);
        SerialScheduler.Cancellable closeRetry = serialScheduler.repeat(CLOSE_RETRY_EVERY, this::sendClose);
        timers.add(drainTimeout);
        timers.add(closeRetry);
        sendClose();
    }

    /** 대기 시간이 지나도 닫히지 않았으면 실패 */
    private void failIfStillClosing() {
        if (phase == Phase.CLOSING) {
            fail("close_unconfirmed");
        }
    }

    /** 끊어 달라고 한 번 보낸다(연결 전이거나 4번 넘으면 안 보냄) */
    private void sendClose() {
        if (phase != Phase.CLOSING || !connected || closeAttempts >= CLOSE_ATTEMPTS) {
            return;
        }
        closeAttempts++;
        try {
            connection.sendClose();
        } catch (RuntimeException e) {
            fail("send_close_failed");
        }
    }

    /** 마감 시각에 끊도록 타이머를 다시 건다 */
    private void scheduleDeadline(Instant deadlineAt) {
        cancel(deadlineTimer);
        Duration left = Duration.between(clock.instant(), deadlineAt);
        Duration delay = left.isNegative() ? Duration.ZERO : left;
        deadlineTimer = serialScheduler.schedule(delay, this::requestClose);
    }

    /** 정상 종료 */
    private void finish() {
        if (phase == Phase.ENDED) {
            return;
        }
        end();
    }

    /** 실패 종료: 실패를 기록한다(통화는 끊는 중으로 남아 다음 감시자가 다시 끊음) */
    private void fail(String reason) {
        if (phase == Phase.ENDED) {
            return;
        }
        // 원인 종류만 남긴다(통화·회원 ID나 대화 내용은 남기지 않음)
        log.warn("[음성 감시] 감시 실패 reason={}", reason);
        try {
            voiceWatchService.fail(target.getWatchId(), target.getCallId());
        } catch (RuntimeException e) {
            // 기록하지 못해도 하트비트가 끊겨 다음 감시자가 다시 선점한다
            log.warn("[음성 감시] 실패 기록 못 함 cause={}", BusinessException.causeOf(e));
        }
        end();
    }

    /** 타이머·연결·실행기를 모두 정리한다. 감시자는 이 뒤로 아무것도 하지 않는다 */
    private void end() {
        phase = Phase.ENDED;
        cancelTimers();
        terminateConnection();
        serialScheduler.shutdown();
        onEnded.run();
    }

    /** OpenAI 연결을 끊는다 */
    private void terminateConnection() {
        if (connection == null) {
            return;
        }
        try {
            connection.terminate();
        } catch (RuntimeException e) {
            // 이미 끊긴 연결
        }
    }

    /** 걸어 둔 타이머를 모두 취소한다 */
    private void cancelTimers() {
        timers.forEach(VoiceWatcher::cancel);
        timers.clear();
        cancel(deadlineTimer);
        cancel(heartbeatTimer);
    }

    /** 타이머 하나를 취소한다 */
    private static void cancel(SerialScheduler.Cancellable timer) {
        if (timer != null) {
            timer.cancel();
        }
    }
}
