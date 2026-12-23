package ur.here.chat.service.reply;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import ur.here.chat.domain.reply.ExchangeRequest;
import ur.here.common.exception.BusinessException;
import ur.here.memory.controller.port.ConversationService;
import ur.here.memory.domain.dto.ConversationBatchRequest;
import ur.here.memory.domain.dto.MessageRequest;
import ur.here.memory.domain.enums.MessageRole;
import ur.here.memory.service.ConversationSummaryQueue;
import ur.here.report.service.ActivitySyncWorker;

/**
 * 답을 보내기 전에 주고받은 말 한 쌍을 계정에 저장한다.
 * 저장에 실패해도 답은 보낸다. 앱이 같은 ID로 다시 저장을 요청한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExchangeSaver {

    private final ConversationService conversationService;
    private final ActivitySyncWorker activitySyncWorker;
    private final ConversationSummaryQueue conversationSummaryQueue;
    private final Clock clock;

    /** 답의 시각을 돌려준다. 앱이 다시 저장할 때 같은 시각을 쓴다 */
    public Instant save(UUID userId, ExchangeRequest exchange, String userText, String replyText) {
        Instant now = clock.instant();
        // 답이 사용자 말보다 앞서 저장되지 않게 시각을 정한다
        Instant assistantAt = exchange.decideAssistantAt(now);
        try {
            MessageRequest userMessage = MessageRequest.of(exchange.getUserMessageId(), MessageRole.USER,
                    userText, exchange.getUserAt(), now);
            MessageRequest assistantMessage = MessageRequest.of(exchange.getAssistantMessageId(), MessageRole.ASSISTANT,
                    replyText, assistantAt, now);
            List<MessageRequest> messages = List.of(userMessage, assistantMessage);
            ConversationBatchRequest batchRequest = ConversationBatchRequest.of(exchange.getBatchId(), messages);
            conversationService.saveBatch(userId, batchRequest);
            // 저장 뒤 활동 집계와 요약은 비동기로
            activitySyncWorker.recountLater(userId);
            conversationSummaryQueue.add(userId, exchange.getBatchId());
        } catch (RuntimeException e) {
            // 답은 이미 만들었으므로 저장 실패로 응답을 실패시키지 않는다
            log.warn("[글 대화] 저장 실패. 앱이 다시 보냄 cause={}", BusinessException.causeOf(e));
        }
        return assistantAt;
    }
}
