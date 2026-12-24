package ur.here.chat.controller;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ur.here.chat.controller.port.LiveTalkService;
import ur.here.chat.controller.request.LiveContextRequest;
import ur.here.chat.controller.request.LiveDelegateRequest;
import ur.here.chat.controller.request.LiveStartRequest;
import ur.here.chat.controller.response.LiveContextResponse;
import ur.here.chat.controller.response.LiveReplyResponse;
import ur.here.chat.controller.response.LiveStartResponse;
import ur.here.chat.domain.ActiveTalk;
import ur.here.chat.domain.ChatMessage;
import ur.here.chat.domain.ConversationMode;
import ur.here.chat.domain.live.LiveStartup;
import ur.here.chat.domain.reply.ReplyRequest;
import ur.here.chat.domain.reply.ReplyResult;
import ur.here.common.crypto.FieldCipher;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.quota.RequestKind;
import ur.here.common.quota.RequestQuota;
import ur.here.common.request.UuidText;
import ur.here.common.security.AuthenticatedMember;
import ur.here.memory.controller.port.MemoryConsentGate;
import ur.here.memory.domain.dto.PendingTurnRequest;
import ur.here.voice.controller.port.VoiceCallService;
import ur.here.voice.domain.dto.StartedCallResult;

/**
 * 통화 중에 앱이 부르는 API: 이번 말에 참고할 맥락, 음성 모델이 위임(delegation)한 답.
 * 이야기 중인 내 통화에서만 받는다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/live")
public class LiveTalkController {

    static final String CALL_HEADER = "x-here-voice-call";

    private final LiveTalkService liveTalkService;
    private final VoiceCallService voiceCallService;
    private final MemoryConsentGate memoryConsentGate;
    private final RequestQuota requestQuota;
    private final FieldCipher fieldCipher;
    private final Clock clock;

    /** 음성 통화를 시작한다. 앱은 받은 SDP로 OpenAI와 직접 연결한다 */
    @PostMapping
    public ResponseEntity<LiveStartResponse> start(AuthenticatedMember member,
            @RequestBody LiveStartRequest startRequest) {
        ServerTiming serverTiming = ServerTiming.start();
        UUID userId = member.getUserId();
        memoryConsentGate.requireConsent(userId);
        serverTiming.mark("consent");

        UUID callId = startRequest.toCallId();
        startRequest.requireCurrentClient();
        LiveStartup startup = liveTalkService.loadStartup(userId);
        serverTiming.mark("context_quota");

        startRequest.requireValidConnection();
        String sdpOffer = startRequest.getSdp();
        Optional<Integer> dataChannelId = startRequest.findDataChannelId();
        StartedCallResult startedCall = liveTalkService.startCall(userId, callId, startup, sdpOffer, dataChannelId);
        serverTiming.mark("provider");

        boolean memoryEnabled = memoryConsentGate.isMemoryEnabled();
        String sentCallId = startRequest.getCallId();
        LiveStartResponse response = LiveStartResponse.of(sentCallId, startedCall, memoryEnabled);
        return ResponseEntity.ok()
                .header(ServerTiming.HEADER, serverTiming.toHeaderValue())
                .body(response);
    }

    /** 이번 말에 참고할 맥락. 앱이 받아서 음성 모델에 넘긴다 */
    @PostMapping("/context")
    public LiveContextResponse findContext(AuthenticatedMember member,
            @RequestBody LiveContextRequest contextRequest,
            @RequestHeader(name = CALL_HEADER, required = false) String callIdText) {
        UUID userId = member.getUserId();
        if (!memoryConsentGate.isMemoryEnabled()) {
            throw new BusinessException(ErrorCode.LIVE_CONTEXT_DISABLED);
        }
        memoryConsentGate.requireConsent(userId);
        requireTalkingCall(userId, callIdText);
        requestQuota.use(userId, RequestKind.VOICE_MEMORY);
        fieldCipher.requireConfigured();

        List<ChatMessage> messages = contextRequest.toChatMessages();
        Instant now = clock.instant();
        List<PendingTurnRequest> pendingTurns = contextRequest.toPendingTurns(now);
        Map<String, Object> turnContext = liveTalkService.findTurnContext(userId, messages, pendingTurns);
        LiveContextResponse response = LiveContextResponse.of(turnContext);
        return response;
    }

    /** 음성 모델이 위임(delegation)한 답을 만든다. 저장은 앱이 통화 기록과 함께 따로 한다 */
    @PostMapping("/delegate")
    public LiveReplyResponse reply(AuthenticatedMember member,
            @RequestBody LiveDelegateRequest delegateRequest,
            @RequestHeader(name = CALL_HEADER, required = false) String callIdText) {
        UUID userId = member.getUserId();
        memoryConsentGate.requireConsent(userId);
        // 이야기 중인 내 통화에서만 위임 답을 만든다
        requireTalkingCall(userId, callIdText);
        requestQuota.use(userId, RequestKind.CHAT);
        if (memoryConsentGate.isMemoryEnabled()) {
            fieldCipher.requireConfigured();
        }

        ActiveTalk activeTalk = delegateRequest.toActiveTalk();
        // 아직 저장되지 않은 통화 중 발화(선호 학습에만 씀)
        Instant now = clock.instant();
        List<PendingTurnRequest> pendingTurns = delegateRequest.toPendingTurns(now);
        ReplyRequest replyRequest = ReplyRequest.builder()
                .userId(userId)
                .mode(ConversationMode.VOICE)
                .activeTalk(activeTalk)
                .pendingTurns(pendingTurns)
                .build();
        ReplyResult replyResult = liveTalkService.delegate(replyRequest);
        LiveReplyResponse response = LiveReplyResponse.from(replyResult);
        return response;
    }

    private void requireTalkingCall(UUID userId, String callIdText) {
        UUID callId = UuidText.find(callIdText)
                .orElseThrow(() -> new BusinessException(ErrorCode.VOICE_CALL_REQUIRED));
        try {
            voiceCallService.requireTalkingCall(userId, callId);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.VOICE_CONTROL_UNAVAILABLE);
        }
    }
}
