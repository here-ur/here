package ur.here.report.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.quota.RequestKind;
import ur.here.common.quota.RequestQuota;
import ur.here.common.request.JsonBodyReader;
import ur.here.common.security.AuthenticatedMember;
import ur.here.memory.controller.port.MemoryConsentGate;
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

    /** 일주일 치 말을 담을 수 있는 크기 */
    private static final int MAX_SKY_BODY_BYTES = 128 * 1024;

    private final SkyPicker skyPicker;
    private final MemoryConsentGate memoryConsentGate;
    private final RequestQuota requestQuota;
    private final JsonBodyReader jsonBodyReader;

    /** 날마다 내가 한 말을 보고 AI가 고른 하늘 */
    @PostMapping("/report-sky")
    public ResponseEntity<ReportSkyResponse> pickSky(AuthenticatedMember member, HttpServletRequest request) {
        UUID userId = member.getUserId();
        memoryConsentGate.requireConsent(userId);
        requestQuota.use(userId, RequestKind.CHAT);
        JsonNode body = jsonBodyReader.read(request, MAX_SKY_BODY_BYTES, JsonBodyReader.DEFAULT_TIMEOUT);
        List<DayTalkRequest> dayTalkList = SkyDaysReader.read(body);
        try {
            List<DaySkyResult> daySkyList = skyPicker.pick(dayTalkList);
            ReportSkyResponse response = ReportSkyResponse.from(daySkyList);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.SKY_FAILED);
        }
    }

    /** 편지는 준비 중이라 로그인과 상관없이 닫혀 있다 */
    @PostMapping("/report-letter")
    public ResponseEntity<Void> createLetter() {
        throw new BusinessException(ErrorCode.REPORT_LETTER_NOT_READY);
    }
}
