package ur.here.common.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import ur.here.common.request.RequestBodyFailure;

/**
 * 모든 실패 응답을 만드는 유일한 곳. 컨트롤러에서 난 예외와, 보안 필터가 넘긴 예외(HandlerExceptionResolver 경유)를
 * 모두 {"error": "..."}로 응답한다. 내부 정보(스택·쿼리·경로)는 응답에 넣지 않는다.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<ErrorResponse> handleBusiness(BusinessException e) {
        ErrorCode code = e.getErrorCode();
        logServerError(code, e);
        return respond(code);
    }

    @ExceptionHandler(RetryLaterException.class)
    ResponseEntity<ErrorResponse> handleRetryLater(RetryLaterException e) {
        ErrorCode code = e.getErrorCode();
        String retryAfter = String.valueOf(e.getRetryAfterSeconds());
        return ResponseEntity.status(code.getStatus())
                .header(HttpHeaders.RETRY_AFTER, retryAfter)
                .body(ErrorResponse.of(code));
    }

    @ExceptionHandler(VersionChangedException.class)
    ResponseEntity<ErrorResponse> handleVersionChanged(VersionChangedException e) {
        ErrorCode code = e.getErrorCode();
        ErrorResponse response = ErrorResponse.of(code, e.getCurrentVersion());
        return ResponseEntity.status(code.getStatus()).body(response);
    }

    /** 답하지 못했어도 앱이 109를 띄울 수 있게 위기 여부를 함께 준다 */
    @ExceptionHandler(ReplyFailedException.class)
    ResponseEntity<ReplyErrorResponse> handleReplyFailed(ReplyFailedException e) {
        ErrorCode code = e.getErrorCode();
        logServerError(code, e);
        ReplyErrorResponse response = ReplyErrorResponse.of(code, e.isCrisis());
        return ResponseEntity.status(code.getStatus()).body(response);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<?> handleUnreadable(HttpMessageNotReadableException e, HandlerMethod handlerMethod) {
        BusinessException failure = RequestBodyFailure.unreadable(handlerMethod, e);
        return respondBodyFailure(failure);
    }

    /** @Valid 검증 실패 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<?> handleInvalid(MethodArgumentNotValidException e, HandlerMethod handlerMethod) {
        BusinessException failure = RequestBodyFailure.invalid(handlerMethod, e);
        return respondBodyFailure(failure);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<?> handleMediaType(HttpMediaTypeNotSupportedException e, HandlerMethod handlerMethod) {
        BusinessException failure = RequestBodyFailure.notJson(handlerMethod, e);
        return respondBodyFailure(failure);
    }

    /** 주소에 적힌 값의 형식이 틀림(예: 기억 ID path variable이 UUID가 아님) */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ErrorResponse> handleWrongPathValue(MethodArgumentTypeMismatchException e) {
        return respond(ErrorCode.BAD_REQUEST);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ErrorResponse> handleNotFound(NoResourceFoundException e) {
        return respond(ErrorCode.NOT_FOUND);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ErrorResponse> handleMethod(HttpRequestMethodNotSupportedException e) {
        return respond(ErrorCode.METHOD_NOT_ALLOWED);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> handleUnexpected(Exception e) {
        log.error("[요청 오류] 예상 못 한 오류 code={} cause={}", ErrorCode.INTERNAL_ERROR, causeType(e), e);
        return respond(ErrorCode.INTERNAL_ERROR);
    }

    private ResponseEntity<?> respondBodyFailure(BusinessException failure) {
        if (failure instanceof ReplyFailedException replyFailure) {
            return handleReplyFailed(replyFailure);
        }
        return handleBusiness(failure);
    }

    private static void logServerError(ErrorCode code, BusinessException e) {
        if (code.getStatus().is5xxServerError()) {
            // 원인 메시지에는 쿼리 값(회원 ID 등)이 들어갈 수 있어 오류 코드와 원인 종류만 남긴다
            log.error("[요청 오류] code={} cause={}", code, causeType(e));
        }
    }

    private static ResponseEntity<ErrorResponse> respond(ErrorCode code) {
        return ResponseEntity.status(code.getStatus())
                .body(ErrorResponse.of(code));
    }

    private static String causeType(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String type = e.getClass().getSimpleName();
        if (root == e) {
            return type;
        }
        return type + " <- " + root.getClass().getSimpleName();
    }
}
