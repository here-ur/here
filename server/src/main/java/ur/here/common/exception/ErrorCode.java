package ur.here.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * 모든 실패의 상태 코드와 사용자 문구. 문구는 지금 Next API와 같다(API 계약). 새 실패는 여기에만 추가한다.
 */
@Getter
public enum ErrorCode {

    // 공통
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "요청 형식을 확인해 주세요."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "찾을 수 없는 요청이에요."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식이에요."),
    JSON_REQUIRED(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "JSON 형식이 필요해요."),
    INVALID_BODY(HttpStatus.BAD_REQUEST, "요청 내용을 확인해 주세요."),
    BODY_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "요청이 너무 커요."),
    BODY_TIMEOUT(HttpStatus.REQUEST_TIMEOUT, "요청 시간이 초과됐어요. 다시 시도해 주세요."),
    REQUEST_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "잠시 쉬었다가 다시 이야기해 주세요. 이용 한도에 도달했어요."),
    REQUEST_LIMIT_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "이용 한도를 확인하지 못했어요. 잠시 뒤 다시 시도해 주세요."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "요청을 처리하지 못했어요. 잠시 뒤 다시 시도해 주세요."),

    // 로그인·회원 (Next의 requireMember와 같은 문구)
    LOGIN_REQUIRED(HttpStatus.UNAUTHORIZED, "로그인이 필요해요."),
    LOGIN_EXPIRED(HttpStatus.UNAUTHORIZED, "로그인이 만료됐어요. 다시 로그인해 주세요."),
    LOGIN_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "로그인 상태를 확인하지 못했어요. 잠시 뒤 다시 시도해 주세요."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "접근할 수 없어요."),
    NOT_MEMBER(HttpStatus.FORBIDDEN, "회원가입을 완료한 뒤 이용해 주세요."),
    WITHDRAWN(HttpStatus.FORBIDDEN, "탈퇴한 계정이에요."),
    ACCOUNT_CHECK_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "계정 상태를 확인하지 못했어요."),
    ACCOUNT_CHECK_UNEXPECTED(HttpStatus.SERVICE_UNAVAILABLE, "계정 상태를 확인하지 못했어요. 잠시 뒤 다시 시도해 주세요."),

    // 대화 암호화 (Next의 requireCipher와 같은 문구)
    DATA_PROTECTION_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "대화 보호 설정을 확인하지 못했어요. 잠시 뒤 다시 시도해 주세요."),
    DATA_DECRYPT_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "요청을 처리하지 못했어요. 잠시 뒤 다시 시도해 주세요."),

    // 음성 (앱은 문구가 아니라 상태 코드만 본다. 값은 Next와 같음)
    INVALID_CALL(HttpStatus.BAD_REQUEST, "invalid_call"),
    VOICE_CALL_NOT_FOUND(HttpStatus.NOT_FOUND, "voice_call_not_found"),
    VOICE_STATUS_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "voice_status_unavailable"),
    VOICE_CLOSE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "voice_close_unavailable"),
    QUOTA_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "남은 대화량을 확인하지 못했어요."),

    // 기억·대화 기록
    CONSENT_STATUS_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "동의 상태를 확인하지 못했어요."),
    MEMORY_CONSENT_REQUIRED(HttpStatus.FORBIDDEN, "개인정보 이용 동의를 먼저 확인해 주세요.", "consent_required"),
    MEMORY_NOT_OPEN(HttpStatus.SERVICE_UNAVAILABLE, "기억 기능이 아직 열리지 않았어요."),
    CONSENT_VERSION_CHANGED(HttpStatus.CONFLICT, "동의 내용이 바뀌었어요. 새로고침한 뒤 새 내용을 확인해 주세요.",
            "consent_version_changed"),
    CONSENT_ITEMS_REQUIRED(HttpStatus.BAD_REQUEST, "필수 동의 항목을 각각 확인해 주세요."),
    CONSENT_SAVE_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "동의를 저장하지 못했어요."),
    MEMORY_NOT_FOUND(HttpStatus.NOT_FOUND, "변경할 기억이 없어요."),
    MEMORY_CHANGE_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "기억 설정을 바꾸지 못했어요."),
    MEMORIES_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "기억을 불러오지 못했어요."),
    CONVERSATION_DISABLED(HttpStatus.NOT_FOUND, "대화 기록을 아직 사용할 수 없어요.", "conversation_disabled"),
    CONVERSATION_SETTING_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "기록 설정을 확인하지 못했어요."),
    CONSENT_REQUIRED(HttpStatus.FORBIDDEN, "변경된 개인정보 이용 동의를 확인해 주세요.", "consent_required"),
    INVALID_HISTORY_CURSOR(HttpStatus.BAD_REQUEST, "기록 위치를 확인해 주세요."),
    HISTORY_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "이전 대화를 불러오지 못했어요. 다시 시도해 주세요."),
    INVALID_CONVERSATION_BATCH(HttpStatus.BAD_REQUEST, "대화 기록 형식을 확인해 주세요."),
    CONVERSATION_SAVE_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "대화 기록을 저장하지 못했어요."),

    // 리포트
    ACTIVITY_DISABLED(HttpStatus.NOT_FOUND, "활동 기록 동기화가 꺼져 있어요."),
    ACTIVITY_CONSENT_REQUIRED(HttpStatus.FORBIDDEN, "개인정보 이용 동의가 필요해요."),
    INVALID_ACTIVITY(HttpStatus.BAD_REQUEST, "기록 형식을 확인해 주세요."),
    ACTIVITY_SYNC_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "정원·라이브러리 기록을 동기화하지 못했어요. 다시 시도할게요."),
    REPORT_LETTER_NOT_READY(HttpStatus.NOT_FOUND, "편지 기능은 준비 중이에요."),
    INVALID_SKY_DAYS(HttpStatus.BAD_REQUEST, "하늘을 고를 날짜와 내용을 확인해 주세요."),
    SKY_DAY_TOO_LONG(HttpStatus.CONTENT_TOO_LARGE, "하루 내용이 너무 길어요."),
    SKY_DAYS_TOO_LONG(HttpStatus.CONTENT_TOO_LARGE, "보낼 내용이 너무 길어요."),
    SKY_NOT_READY(HttpStatus.SERVICE_UNAVAILABLE, "하늘 고르기가 아직 설정되지 않았어요."),
    SKY_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "하늘을 고르는 시간이 길어졌어요. 잠시 뒤 다시 시도해 주세요."),
    SKY_FAILED(HttpStatus.BAD_GATEWAY, "하늘을 고르지 못했어요. 잠시 뒤 다시 시도해 주세요."),

    // AI 호출 (Runyour)
    AI_KEY_REJECTED(HttpStatus.SERVICE_UNAVAILABLE, "채팅 연결 인증을 확인해 주세요."),
    AI_BUSY(HttpStatus.TOO_MANY_REQUESTS, "지금은 요청이 많아요. 잠시 뒤 다시 보내 주세요."),
    AI_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "답변 시간이 길어졌어요. 잠시 뒤 다시 보내 주세요."),
    AI_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "채팅 서비스가 잠시 어려워요. 조금 뒤 다시 보내 주세요."),
    AI_INVALID_RESPONSE(HttpStatus.BAD_GATEWAY, "요청을 처리하지 못했어요. 잠시 뒤 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String message;
    /** 앱이 실패 종류를 구분할 때 보는 값(응답의 code). 대부분의 실패에는 없다 */
    private final String clientCode;

    ErrorCode(HttpStatus status, String message) {
        this(status, message, null);
    }

    ErrorCode(HttpStatus status, String message, String clientCode) {
        this.status = status;
        this.message = message;
        this.clientCode = clientCode;
    }
}
