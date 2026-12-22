package ur.here.voice.controller;

import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.security.AuthenticatedMember;
import ur.here.voice.controller.port.VoiceCallService;
import ur.here.voice.controller.response.CallStatusResponse;
import ur.here.voice.controller.response.QuotaResponse;
import ur.here.voice.domain.dto.CallStatusResult;
import ur.here.voice.domain.dto.VoiceQuotaResult;

/**
 * 음성 통화 조회 API.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api")
public class VoiceCallController {

    private static final Pattern CALL_ID = Pattern.compile("[a-fA-F0-9-]{36}");

    private final VoiceCallService voiceCallService;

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
}
