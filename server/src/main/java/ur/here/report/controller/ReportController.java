package ur.here.report.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.quota.RequestKind;
import ur.here.common.quota.RequestQuota;
import ur.here.common.security.AuthenticatedMember;
import ur.here.memory.controller.port.MemoryConsentGate;
import ur.here.report.controller.request.ReportSkyRequest;
import ur.here.report.controller.response.ReportSkyResponse;
import ur.here.report.domain.dto.DaySkyResult;
import ur.here.report.domain.dto.DayTalkRequest;
import ur.here.report.service.SkyPicker;

/**
 * 리포트 API.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api")
public class ReportController {

    private final SkyPicker skyPicker;
    private final MemoryConsentGate memoryConsentGate;
    private final RequestQuota requestQuota;

    /** 날마다 내가 한 말을 보고 AI가 고른 하늘 */
    @PostMapping("/report-sky")
    public ReportSkyResponse pickSky(AuthenticatedMember member,
            @RequestBody ReportSkyRequest skyRequest) {
        UUID userId = member.getUserId();
        memoryConsentGate.requireConsent(userId);
        requestQuota.use(userId, RequestKind.CHAT);
        List<DayTalkRequest> dayTalkList = skyRequest.toDayTalks();
        try {
            List<DaySkyResult> daySkyList = skyPicker.pick(dayTalkList);
            ReportSkyResponse response = ReportSkyResponse.from(daySkyList);
            return response;
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.SKY_FAILED);
        }
    }

    /** 편지는 준비 중이라 로그인과 상관없이 닫혀 있다 */
    @PostMapping("/report-letter")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void createLetter() {
        throw new BusinessException(ErrorCode.REPORT_LETTER_NOT_READY);
    }
}
