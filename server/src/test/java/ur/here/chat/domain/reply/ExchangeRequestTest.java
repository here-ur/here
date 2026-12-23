package ur.here.chat.domain.reply;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ExchangeRequestTest {

    private static final Instant USER_AT = Instant.parse("2026-12-16T03:00:00Z");

    @Test
    void 휴대폰_시계가_서버보다_빨라도_답은_회원의_말보다_뒤에_놓인다() {
        // given
        ExchangeRequest exchange = ExchangeRequest.builder()
                .batchId(UUID.randomUUID())
                .userMessageId(UUID.randomUUID())
                .assistantMessageId(UUID.randomUUID())
                .userAt(USER_AT)
                .build();
        Instant serverTime = USER_AT.minusSeconds(60);

        // when
        Instant assistantAt = exchange.decideAssistantAt(serverTime);

        // then
        assertThat(assistantAt).isAfter(USER_AT);
    }

    @Test
    void 저장하는_답의_시각은_앱에_알려_준_시각과_같다() {
        // given: 앱은 밀리초까지만 받는다
        ExchangeRequest exchange = ExchangeRequest.builder()
                .batchId(UUID.randomUUID())
                .userMessageId(UUID.randomUUID())
                .assistantMessageId(UUID.randomUUID())
                .userAt(USER_AT)
                .build();
        Instant serverTime = USER_AT.plusNanos(5_123_456_000L);

        // when
        Instant assistantAt = exchange.decideAssistantAt(serverTime);

        // then
        Instant sentToApp = Instant.ofEpochMilli(assistantAt.toEpochMilli());
        assertThat(assistantAt).isEqualTo(sentToApp);
    }
}
