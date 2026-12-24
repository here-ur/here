package ur.here.chat.controller.request;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.chat.domain.reply.ExchangeRequest;
import ur.here.common.request.UuidText;

/** 글 대화 요청 */
@Getter
@NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
public class ChatRequest extends TalkRequest {

    /** 답의 시각을 앱이 정한다 */
    private static final String APP_TIME_VERSION = "v1";
    /** 답의 시각을 서버가 정한다 */
    private static final String SERVER_TIME_VERSION = "v2";

    /** 주고받은 말을 저장할 ID와 시각. 저장을 앱이 하는 예전 앱에는 없다 */
    private History history;

    /** 저장할 정보가 없거나 잘못됐으면 비어 있다(답은 준다) */
    public Optional<ExchangeRequest> toExchange(String historyVersion) {
        boolean appTime = APP_TIME_VERSION.equals(historyVersion);
        boolean serverTime = SERVER_TIME_VERSION.equals(historyVersion);
        if (history == null || (!appTime && !serverTime)) {
            return Optional.empty();
        }
        return history.toExchange(appTime);
    }

    @Getter
    @NoArgsConstructor(access = AccessLevel.PRIVATE) // Jackson 전용
    static class History {

        private static final double MAX_SAFE_INTEGER = 9_007_199_254_740_991d;

        private String batchId;
        private String userMessageId;
        private String assistantMessageId;
        /** 말한 시각(ms) */
        private Double userAt;
        private Double assistantAt;

        private Optional<ExchangeRequest> toExchange(boolean appTime) {
            Optional<UUID> batch = UuidText.find(batchId);
            Optional<UUID> userMessage = UuidText.find(userMessageId);
            Optional<UUID> assistantMessage = UuidText.find(assistantMessageId);
            boolean idsSent = batch.isPresent() && userMessage.isPresent() && assistantMessage.isPresent();
            if (!idsSent || !isTime(userAt) || !isTime(assistantAt)) {
                return Optional.empty();
            }
            Instant userSpokenAt = Instant.ofEpochMilli(userAt.longValue());
            Instant appAssistantAt = Instant.ofEpochMilli(assistantAt.longValue());
            Optional<Instant> decidedAt = appTime ? Optional.of(appAssistantAt) : Optional.empty();
            ExchangeRequest exchangeRequest = ExchangeRequest.builder()
                    .batchId(batch.get())
                    .userMessageId(userMessage.get())
                    .assistantMessageId(assistantMessage.get())
                    .userAt(userSpokenAt)
                    .assistantAt(decidedAt)
                    .build();
            return Optional.of(exchangeRequest);
        }

        /** 앱(JavaScript)이 정확히 나타낼 수 있는 수인지 */
        private static boolean isTime(Double millis) {
            return millis != null && Math.abs(millis) <= MAX_SAFE_INTEGER;
        }
    }
}
