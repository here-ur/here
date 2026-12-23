package ur.here.chat.controller.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.chat.domain.reply.ReplyResult;

/**
 * POST /api/chat 응답. 대화 내용이 있어 toString을 만들지 않는다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ChatResponse {

    private final String reply;
    /** true면 앱이 109 안내를 보여 준다 */
    private final boolean crisis;
    /** 도움받기 안내. 지금은 쓰지 않지만 앱이 읽는 값이라 남긴다 */
    private final boolean suggest;
    /** 저장한 답의 시각(밀리초). 저장하지 않았으면 뺀다 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private final Long assistantAt;

    public static ChatResponse of(ReplyResult replyResult, Optional<Instant> assistantAt) {
        Long assistantMillis = assistantAt.map(Instant::toEpochMilli).orElse(null);
        return new ChatResponse(replyResult.getText(), replyResult.isCrisis(), false, assistantMillis);
    }
}
