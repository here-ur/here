package ur.here.chat.controller.port;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import ur.here.chat.domain.reply.ExchangeRequest;
import ur.here.chat.domain.reply.ReplyRequest;
import ur.here.chat.domain.reply.ReplyResult;

/**
 * 글 대화(/api/chat): 고양이의 답 만들기와 주고받은 말 저장.
 */
public interface ChatService {

    /** 자료 모으기부터 검색까지 합친 답변 제한 시간. 요청 본문 읽기에도 같은 값을 쓴다 */
    Duration REPLY_TIMEOUT = Duration.ofSeconds(45);

    /** 고양이의 답. 실패는 위기 여부가 붙은 ReplyFailedException */
    ReplyResult reply(ReplyRequest replyRequest);

    /** 주고받은 말을 저장하고 답의 시각을 돌려준다. 저장에 실패해도 예외 없이 시각만 돌려준다(앱이 다시 보냄) */
    Instant saveExchange(UUID userId, ExchangeRequest exchangeRequest, String userText, String replyText);
}
