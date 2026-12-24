package ur.here.chat.controller.request;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.memory.domain.enums.MessageRole;

/** 앱이 보낸 대화 한 마디. content는 원문이라 로그에 찍히지 않게 toString을 만들지 않는다 */
@Getter
@NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
class TalkMessage {

    private String role;
    private String content;

    /** 역할이 맞고 빈 말이 아닌지 */
    boolean isValid() {
        boolean knownRole = MessageRole.find(role).isPresent();
        return knownRole && content != null && !content.isBlank();
    }

    MessageRole toRole() {
        return MessageRole.find(role).orElseThrow();
    }
}
