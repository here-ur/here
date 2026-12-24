package ur.here.chat.controller.request;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import java.util.Optional;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.request.RequestBodyRule;
import ur.here.common.request.UuidText;

/** 음성 통화 시작 요청 */
@Getter
@NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
@RequestBodyRule(maxBytes = 64 * 1024, invalid = ErrorCode.INVALID_VOICE_REQUEST)
public class LiveStartRequest {

    /** 시작 확인 시점부터 시간을 세는 방식. 이 값이 아니면 예전 화면이라 남은 시간을 잘못 보여 준다 */
    private static final double METERING_VERSION = 2;
    private static final String SDP_START = "v=0";
    private static final int MAX_SDP_CHARS = 60_000;
    private static final int DATA_CHANNEL_ID = 4;

    /** 앱이 만든 통화 ID */
    private String callId;
    private Double meteringVersion;
    private String sdp;
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer dcid;
    @JsonSetter(nulls = Nulls.FAIL)
    private Boolean standby;

    public UUID toCallId() {
        return UuidText.find(callId).orElseThrow(LiveStartRequest::invalid);
    }

    public void requireCurrentClient() {
        if (meteringVersion == null || meteringVersion != METERING_VERSION) {
            throw new BusinessException(ErrorCode.VOICE_CLIENT_OUTDATED);
        }
    }

    /** 미리 연결해 두는 방식(standby)은 없앴고, 데이터 채널은 없거나 4번만 받는다 */
    public void requireValidConnection() {
        boolean validSdp = sdp != null && sdp.startsWith(SDP_START) && sdp.length() <= MAX_SDP_CHARS;
        boolean validChannel = dcid == null || dcid == DATA_CHANNEL_ID;
        boolean standbyAsked = Boolean.TRUE.equals(standby);
        if (!validSdp || !validChannel || standbyAsked) {
            throw invalid();
        }
    }

    public Optional<Integer> findDataChannelId() {
        return Optional.ofNullable(dcid);
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.INVALID_VOICE_REQUEST);
    }
}
