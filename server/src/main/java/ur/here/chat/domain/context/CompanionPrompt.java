package ur.here.chat.domain.context;

import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 답변 AI에 보낼 지시문. 기억과 이름이 들어 있어 toString을 만들지 않는다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class CompanionPrompt {

    private final String instructions;
    /** 대화 바로 뒤에 한 번 더 붙이는 지시 */
    private final Optional<String> reminder;

    public static CompanionPrompt of(String instructions, Optional<String> reminder) {
        return new CompanionPrompt(instructions, reminder);
    }

    /** 지시문 하나로 합친 글 */
    public String joined() {
        return reminder.map(text -> instructions + "\n" + text).orElse(instructions);
    }
}
