package ur.here.voice.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.request.JsonBodyReader;
import ur.here.common.security.AuthenticatedMember;
import ur.here.voice.controller.port.VoiceCallService;
import ur.here.voice.controller.response.CallStatusResponse;
import ur.here.voice.controller.response.CloseRequestResponse;
import ur.here.voice.controller.response.QuotaResponse;
import ur.here.voice.domain.dto.CallStatusResult;
import ur.here.voice.domain.dto.VoiceQuotaResult;

/**
 * 음성 통화 상태·남은 시간 조회와 종료 요청 API.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api")
public class VoiceCallController {

    private static final Pattern CALL_ID = Pattern.compile("[a-fA-F0-9-]{36}");
    private static final Duration CLOSE_BODY_TIMEOUT = Duration.ofSeconds(3);

    private final VoiceCallService voiceCallService;
    private final JsonBodyReader jsonBodyReader;

    /** 통화가 시작·종료됐는지. 앱이 통화를 연결하는 동안 여러 번 부른다 */
    @GetMapping("/live/status")
    public ResponseEntity<CallStatusResponse> getCallStatus(AuthenticatedMember member,
            @RequestParam(required = false) String callId) {
        if (callId == null || !CALL_ID.matcher(callId).matches()) {
            throw new BusinessException(ErrorCode.INVALID_CALL);
        }
        try {
            UUID voiceCallId = UUID.fromString(callId);
            CallStatusResult callStatus = voiceCallService.findCallStatus(member.getUserId(), voiceCallId);
            CallStatusResponse response = CallStatusResponse.from(callStatus);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.VOICE_STATUS_UNAVAILABLE);
        }
    }

    /** 통화 종료 요청. 아직 끝나지 않은 내 통화가 있었는지 돌려준다 */
    @PostMapping("/live/close")
    public ResponseEntity<CloseRequestResponse> requestClose(AuthenticatedMember member, HttpServletRequest request) {
        String callId = readCallId(request);
        try {
            UUID voiceCallId = UUID.fromString(callId);
            boolean requested = voiceCallService.requestClose(member.getUserId(), voiceCallId);
            CloseRequestResponse response = CloseRequestResponse.of(requested);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.VOICE_CLOSE_UNAVAILABLE);
        }
    }

    /** 남은 음성 시간. 메뉴 아래에 보인다 */
    @GetMapping("/quota")
    public ResponseEntity<QuotaResponse> getQuota(AuthenticatedMember member) {
        try {
            VoiceQuotaResult quota = voiceCallService.findQuota(member.getUserId());
            QuotaResponse response = QuotaResponse.from(quota);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.QUOTA_UNAVAILABLE);
        }
    }

    /** 본문을 읽지 못해도 앱에는 종료 실패로 알린다(앱이 다시 요청하게) */
    private String readCallId(HttpServletRequest request) {
        JsonNode body;
        try {
            body = jsonBodyReader.read(request, JsonBodyReader.SMALL_BODY_BYTES, CLOSE_BODY_TIMEOUT);
        } catch (BusinessException e) {
            throw new BusinessException(ErrorCode.VOICE_CLOSE_UNAVAILABLE, e);
        }
        if (body.isNull()) {
            throw new BusinessException(ErrorCode.VOICE_CLOSE_UNAVAILABLE);
        }
        JsonNode callId = body.path("callId");
        if (!callId.isString() || !CALL_ID.matcher(callId.asString()).matches()) {
            throw new BusinessException(ErrorCode.INVALID_CALL);
        }
        return callId.asString();
    }
}
