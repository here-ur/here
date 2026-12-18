package ur.here.common.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * 모든 실패의 상태 코드와 사용자 문구. 문구는 지금 Next API와 같다(API 계약). 새 실패는 여기에만 추가한다.
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    // 공통
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "요청 형식을 확인해 주세요."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "찾을 수 없는 요청이에요."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식이에요."),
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

    // AI 호출 (Runyour). 사용자 응답 문구는 해당 API를 옮길 때 Next와 맞춘다
    AI_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "요청을 처리하지 못했어요. 잠시 뒤 다시 시도해 주세요."),
    AI_INVALID_RESPONSE(HttpStatus.BAD_GATEWAY, "요청을 처리하지 못했어요. 잠시 뒤 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String message;
}
