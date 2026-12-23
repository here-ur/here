package ur.here.chat.controller;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

/** 통화 시작 요청의 본문을 읽는다 */
final class LiveStartReader {

    private static final Pattern CALL_ID = Pattern.compile("[a-fA-F0-9-]{36}");
    /** 시작 확인 시점부터 시간을 세는 방식. 이 값이 아니면 예전 화면이라 남은 시간을 잘못 보여 준다 */
    private static final double METERING_VERSION = 2;
    private static final String SDP_START = "v=0";
    private static final int MAX_SDP_CHARS = 60_000;
    private static final int DATA_CHANNEL_ID = 4;

    private LiveStartReader() {
    }

    /** 앱이 만든 통화 ID */
    static UUID readCallId(JsonNode body) {
        String callIdText = body.path("callId").asString("");
        if (!body.path("callId").isString() || !CALL_ID.matcher(callIdText).matches()) {
            throw new BusinessException(ErrorCode.INVALID_VOICE_REQUEST);
        }
        try {
            return UUID.fromString(callIdText);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_VOICE_REQUEST, e);
        }
    }

    static void requireCurrentClient(JsonNode body) {
        JsonNode version = body.path("meteringVersion");
        if (!version.isNumber() || version.doubleValue() != METERING_VERSION) {
            throw new BusinessException(ErrorCode.VOICE_CLIENT_OUTDATED);
        }
    }

    static String readSdpOffer(JsonNode body) {
        JsonNode sdp = body.path("sdp");
        String sdpOffer = sdp.asString("");
        boolean valid = sdp.isString() && sdpOffer.startsWith(SDP_START) && sdpOffer.length() <= MAX_SDP_CHARS;
        if (!valid) {
            throw new BusinessException(ErrorCode.INVALID_VOICE_REQUEST);
        }
        return sdpOffer;
    }

    /** 없거나 4만 받는다 */
    static Optional<Integer> readDataChannelId(JsonNode body) {
        JsonNode channelId = body.path("dcid");
        if (channelId.isMissingNode()) {
            return Optional.empty();
        }
        if (!channelId.isNumber() || channelId.doubleValue() != DATA_CHANNEL_ID) {
            throw new BusinessException(ErrorCode.INVALID_VOICE_REQUEST);
        }
        return Optional.of(DATA_CHANNEL_ID);
    }

    /** 미리 연결해 두는 방식(standby)은 없앴다. 없거나 false만 받는다 */
    static void requireNoStandby(JsonNode body) {
        JsonNode standby = body.path("standby");
        boolean absentOrFalse = standby.isMissingNode() || (standby.isBoolean() && !standby.booleanValue());
        if (!absentOrFalse) {
            throw new BusinessException(ErrorCode.INVALID_VOICE_REQUEST);
        }
    }
}
