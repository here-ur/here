package ur.here.chat.controller.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.chat.domain.reply.ReplyResult;
import ur.here.chat.domain.search.WebSource;

/**
 * POST /api/live/delegate 응답. 대화 내용이 있어 toString을 만들지 않는다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class LiveReplyResponse {

    private final String reply;
    /** true면 앱이 109 안내를 보여 준다 */
    private final boolean crisis;
    /** 도움받기 안내. 지금은 쓰지 않지만 앱이 읽는 값이라 남긴다 */
    private final boolean suggest;
    /** 웹에서 확인한 출처. 음성은 주소를 읽지 않으므로 화면에만 보여 준다. 없으면 뺀다 */
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private final List<WebSource> sources;

    public static LiveReplyResponse from(ReplyResult replyResult) {
        return new LiveReplyResponse(replyResult.getText(), replyResult.isCrisis(), false, replyResult.getSources());
    }
}
