package ur.here.memory.domain.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 선호를 어떻게 알게 됐는지. code는 암호화 aad에 들어가므로 바꾸면 저장된 값을 풀 수 없다.
 */
@Getter
@RequiredArgsConstructor
public enum PreferenceKind {

    /** 사용자가 직접 말한 설정이나 지우기 */
    EXPLICIT("explicit"),
    /** 답변 방식에 대한 반응. 다른 날 두 번 같아야 선호로 본다 */
    FEEDBACK("feedback");

    private final String code;
}
