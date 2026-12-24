package ur.here.voice.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.request.UuidText;
import ur.here.common.security.AuthenticatedMember;
import ur.here.voice.controller.port.VoiceCallService;
import ur.here.voice.controller.request.CallCloseRequest;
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

    private final VoiceCallService voiceCallService;

    /** 통화가 시작·종료됐는지. 앱이 통화를 연결하는 동안 여러 번 부른다 */
    @GetMapping("/live/status")
    public CallStatusResponse getCallStatus(AuthenticatedMember member,
            @RequestParam(required = false) String callId) {
        UUID voiceCallId = UuidText.find(callId).orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CALL));
        try {
            CallStatusResult callStatus = voiceCallService.findCallStatus(member.getUserId(), voiceCallId);
            CallStatusResponse response = CallStatusResponse.from(callStatus);
            return response;
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.VOICE_STATUS_UNAVAILABLE);
        }
    }

    /** 통화 종료 요청. 아직 끝나지 않은 내 통화가 있었는지 돌려준다 */
    @PostMapping("/live/close")
    public CloseRequestResponse requestClose(AuthenticatedMember member,
            @RequestBody CallCloseRequest closeRequest) {
        UUID voiceCallId = closeRequest.toCallId();
        try {
            boolean requested = voiceCallService.requestClose(member.getUserId(), voiceCallId);
            CloseRequestResponse response = CloseRequestResponse.of(requested);
            return response;
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.VOICE_CLOSE_UNAVAILABLE);
        }
    }

    /** 남은 음성 시간. 메뉴 아래에 보인다 */
    @GetMapping("/quota")
    public QuotaResponse getQuota(AuthenticatedMember member) {
        try {
            VoiceQuotaResult quota = voiceCallService.findQuota(member.getUserId());
            QuotaResponse response = QuotaResponse.from(quota);
            return response;
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.QUOTA_UNAVAILABLE);
        }
    }
}
