package ur.here.chat.service;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ur.here.chat.controller.port.ChatService;
import ur.here.chat.domain.reply.ExchangeRequest;
import ur.here.chat.domain.reply.ReplyRequest;
import ur.here.chat.domain.reply.ReplyResult;
import ur.here.chat.service.reply.ExchangeSaver;
import ur.here.chat.service.reply.ReplyMaker;

/**
 * 글 대화. 답 만들기는 reply 패키지(ReplyMaker), 저장은 ExchangeSaver가 한다.
 */
@Service
@RequiredArgsConstructor
public class ChatServiceImpl implements ChatService {

    private final ReplyMaker replyMaker;
    private final ExchangeSaver exchangeSaver;

    @Override
    public ReplyResult reply(ReplyRequest replyRequest) {
        return replyMaker.reply(replyRequest);
    }

    @Override
    public Instant saveExchange(UUID userId, ExchangeRequest exchangeRequest, String userText, String replyText) {
        return exchangeSaver.save(userId, exchangeRequest, userText, replyText);
    }
}
