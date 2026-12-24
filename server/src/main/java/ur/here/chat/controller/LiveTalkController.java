package ur.here.chat.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import ur.here.chat.controller.port.LiveTalkService;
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
import ur.here.common.request.JsonBodyReader;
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
    private static final Pattern CALL_ID = Pattern.compile("[a-fA-F0-9-]{36}");
    private static final int MAX_CONTEXT_BODY_BYTES = 256_000;
    private static final int MAX_START_BODY_BYTES = 64 * 1024;

    private final LiveTalkService liveTalkService;
    private final VoiceCallService voiceCallService;
    private final MemoryConsentGate memoryConsentGate;
    private final RequestQuota requestQuota;
    private final FieldCipher fieldCipher;
    private final ReplyBodyReader replyBodyReader;
    private final JsonBodyReader jsonBodyReader;
    private final Clock clock;

    /** 음성 통화를 시작한다. 앱은 받은 SDP로 OpenAI와 직접 연결한다 */
    @PostMapping
    public ResponseEntity<LiveStartResponse> start(AuthenticatedMember member, HttpServletRequest request) {
        ServerTiming serverTiming = ServerTiming.start();
        UUID userId = member.getUserId();
        memoryConsentGate.requireConsent(userId);
        serverTiming.mark("consent");

        JsonNode body = jsonBodyReader.read(request, MAX_START_BODY_BYTES, JsonBodyReader.DEFAULT_TIMEOUT);
        UUID callId = LiveStartReader.readCallId(body);
        LiveStartReader.requireCurrentClient(body);
        LiveStartup startup = liveTalkService.loadStartup(userId);
        serverTiming.mark("context_quota");

        String sdpOffer = LiveStartReader.readSdpOffer(body);
        Optional<Integer> dataChannelId = LiveStartReader.readDataChannelId(body);
        LiveStartReader.requireNoStandby(body);
        StartedCallResult startedCall = liveTalkService.startCall(userId, callId, startup, sdpOffer, dataChannelId);
        serverTiming.mark("provider");

        boolean memoryEnabled = memoryConsentGate.isMemoryEnabled();
        String sentCallId = body.path("callId").asString();
        LiveStartResponse response = LiveStartResponse.of(sentCallId, startedCall, memoryEnabled);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(ServerTiming.HEADER, serverTiming.toHeaderValue())
                .body(response);
    }

    /** 이번 말에 참고할 맥락. 앱이 받아서 음성 모델에 넘긴다 */
    @PostMapping("/context")
    public ResponseEntity<LiveContextResponse> findContext(AuthenticatedMember member, HttpServletRequest request) {
        UUID userId = member.getUserId();
        if (!memoryConsentGate.isMemoryEnabled()) {
            throw new BusinessException(ErrorCode.LIVE_CONTEXT_DISABLED);
        }
        memoryConsentGate.requireConsent(userId);
        requireTalkingCall(userId, request);
        requestQuota.use(userId, RequestKind.VOICE_MEMORY);
        requireCipher();

        JsonNode body = readContextBody(request);
        JsonNode messageNodes = body.path("messages");
        List<ChatMessage> messages = ContextMessageReader.read(messageNodes);
        JsonNode turnNodes = body.path("pendingPreferenceTurns");
        Instant now = clock.instant();
        List<PendingTurnRequest> pendingTurns = PendingTurnReader.read(turnNodes, now);
        Map<String, Object> turnContext = liveTalkService.findTurnContext(userId, messages, pendingTurns);
        LiveContextResponse response = LiveContextResponse.of(turnContext);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    /** 음성 모델이 위임(delegation)한 답을 만든다. 저장은 앱이 통화 기록과 함께 따로 한다 */
    @PostMapping("/delegate")
    public ResponseEntity<LiveReplyResponse> reply(AuthenticatedMember member, HttpServletRequest request) {
        UUID userId = member.getUserId();
        memoryConsentGate.requireConsent(userId);
        // 이야기 중인 내 통화에서만 위임 답을 만든다
        requireTalkingCall(userId, request);
        requestQuota.use(userId, RequestKind.CHAT);
        if (memoryConsentGate.isMemoryEnabled()) {
            requireCipher();
        }

        JsonNode body = replyBodyReader.read(request);
        ActiveTalk activeTalk = replyBodyReader.readActiveTalk(body);
        // 아직 저장되지 않은 통화 중 발화(선호 학습에만 씀)
        List<PendingTurnRequest> pendingTurns = replyBodyReader.readPendingTurns(body);
        ReplyRequest replyRequest = ReplyRequest.builder()
                .userId(userId)
                .mode(ConversationMode.VOICE)
                .activeTalk(activeTalk)
                .pendingTurns(pendingTurns)
                .build();
        ReplyResult replyResult = liveTalkService.delegate(replyRequest);
        LiveReplyResponse response = LiveReplyResponse.from(replyResult);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    private void requireTalkingCall(UUID userId, HttpServletRequest request) {
        String callIdText = request.getHeader(CALL_HEADER);
        if (callIdText == null || !CALL_ID.matcher(callIdText).matches()) {
            throw new BusinessException(ErrorCode.VOICE_CALL_REQUIRED);
        }
        try {
            UUID callId = UUID.fromString(callIdText);
            voiceCallService.requireTalkingCall(userId, callId);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.VOICE_CONTROL_UNAVAILABLE);
        }
    }

    private void requireCipher() {
        if (!fieldCipher.isConfigured()) {
            throw new BusinessException(ErrorCode.DATA_PROTECTION_UNAVAILABLE);
        }
    }

    private JsonNode readContextBody(HttpServletRequest request) {
        try {
            return jsonBodyReader.read(request, MAX_CONTEXT_BODY_BYTES, JsonBodyReader.DEFAULT_TIMEOUT);
        } catch (BusinessException e) {
            throw new BusinessException(ErrorCode.INVALID_MESSAGES, e);
        }
    }
}
