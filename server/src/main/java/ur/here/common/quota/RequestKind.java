package ur.here.common.quota;

import java.util.Locale;

/**
 * 횟수를 따로 세는 요청 종류. DB에는 소문자로 저장한다.
 */
public enum RequestKind {

    /** AI를 부르는 부가 기능(리포트 표정, 웹 검색) */
    CHAT,
    /** 글 대화 */
    TEXT_REQUEST,
    /** 음성 통화 시작 */
    REALTIME,
    /** 대화 저장 */
    VOICE_MEMORY,
    /** 홈 인사 */
    HOME_GREETING;

    /** DB의 resource 열에 쓰는 이름 */
    String resource() {
        return name().toLowerCase(Locale.ROOT);
    }
}
