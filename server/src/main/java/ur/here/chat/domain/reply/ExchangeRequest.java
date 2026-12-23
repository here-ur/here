package ur.here.chat.domain.reply;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import lombok.Builder;
import lombok.Getter;

/**
 * 주고받은 말 한 쌍을 저장할 ID와 시각. 앱이 정해서 보낸다.
 */
@Getter
@Builder
public final class ExchangeRequest {

    private final UUID batchId;
    private final UUID userMessageId;
    private final UUID assistantMessageId;
    private final Instant userAt;
    /** 예전 앱이 정한 답의 시각. 비어 있으면 서버가 정한다 */
    @Builder.Default
    private final Optional<Instant> assistantAt = Optional.empty();

    /**
     * 답의 시각. 서버가 정할 때도 회원의 말보다는 뒤여야 순서가 맞는다.
     * 앱은 밀리초로 받아 같은 답을 다시 보내므로, 저장하는 값도 밀리초로 맞춘다(다르면 다른 원문으로 보고 거절됨).
     */
    public Instant decideAssistantAt(Instant now) {
        if (assistantAt.isPresent()) {
            return assistantAt.get();
        }
        Instant afterUser = userAt.plusMillis(1);
        Instant serverTime = now.truncatedTo(ChronoUnit.MILLIS);
        return serverTime.isAfter(afterUser) ? serverTime : afterUser;
    }
}
