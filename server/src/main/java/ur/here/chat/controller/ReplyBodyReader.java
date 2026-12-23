package ur.here.chat.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import ur.here.chat.domain.ActiveTalk;
import ur.here.chat.controller.port.ChatService;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.exception.ReplyFailedException;
import ur.here.common.request.JsonBodyReader;
import ur.here.memory.domain.dto.PendingTurnRequest;

/**
 * 답을 요청하는 본문을 읽는다. 글과 음성이 함께 쓴다.
 * 답 요청의 실패 응답에는 늘 위기 여부가 붙는데, 아직 내용을 확인하기 전이라 false로 준다.
 */
@RequiredArgsConstructor
@Component
class ReplyBodyReader {

    private static final int MAX_BODY_BYTES = 256 * 1024;
    /** 본문을 읽다 난 실패를 대화의 문구로 바꾼다 */
    private static final Map<ErrorCode, ErrorCode> BODY_ERRORS = Map.of(
            ErrorCode.JSON_REQUIRED, ErrorCode.CHAT_JSON_REQUIRED,
            ErrorCode.BODY_TOO_LARGE, ErrorCode.CHAT_TOO_LONG,
            ErrorCode.BODY_TIMEOUT, ErrorCode.AI_TIMEOUT);

    private final JsonBodyReader jsonBodyReader;
    private final Clock clock;

    JsonNode read(HttpServletRequest request) {
        try {
            return jsonBodyReader.read(request, MAX_BODY_BYTES, ChatService.REPLY_TIMEOUT);
        } catch (BusinessException e) {
            ErrorCode errorCode = BODY_ERRORS.getOrDefault(e.getErrorCode(), ErrorCode.INVALID_CHAT_REQUEST);
            BusinessException cause = new BusinessException(errorCode, e);
            throw new ReplyFailedException(cause, false);
        }
    }

    ActiveTalk readActiveTalk(JsonNode body) {
        try {
            return ActiveTalkReader.read(body);
        } catch (BusinessException e) {
            throw new ReplyFailedException(e, false);
        }
    }

    /** 아직 서버에 저장되지 않은 회원의 말. 음성만 보낸다 */
    List<PendingTurnRequest> readPendingTurns(JsonNode body) {
        try {
            JsonNode turnNodes = body.path("pendingPreferenceTurns");
            return PendingTurnReader.read(turnNodes, clock.instant());
        } catch (BusinessException e) {
            BusinessException cause = new BusinessException(ErrorCode.INVALID_CHAT_REQUEST, e);
            throw new ReplyFailedException(cause, false);
        }
    }
}
