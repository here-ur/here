package ur.here.chat.controller.request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import ur.here.common.config.TestJsonMappers;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.domain.dto.PendingTurnRequest;

class PendingTurnTest {

    private static final Instant NOW = Instant.parse("2026-12-16T00:00:00Z");
    private static final String FIRST_ID = "00000000-0000-4000-8000-000000000001";
    private static final String SECOND_ID = "00000000-0000-4000-8000-000000000002";

    private final JsonMapper jsonMapper = TestJsonMappers.requestMapper();

    @Test
    void 저장되지_않은_말을_말한_순서로_읽는다() {
        // given
        List<PendingTurn> pendingTurns = turns(turn(FIRST_ID, "나중", NOW), turn(SECOND_ID, "먼저", NOW.minusSeconds(60)));

        // when
        List<PendingTurnRequest> turns = PendingTurn.toRequests(pendingTurns, NOW);

        // then
        assertThat(turns).extracting(PendingTurnRequest::getContent).containsExactly("먼저", "나중");
    }

    @Test
    void 보관_기간이_지났거나_미래의_말은_뺀다() {
        // given
        List<PendingTurn> pendingTurns = turns(turn(FIRST_ID, "한 달 전", NOW.minus(Duration.ofDays(30))),
                turn(SECOND_ID, "내일", NOW.plus(Duration.ofDays(1))));

        // when
        List<PendingTurnRequest> turns = PendingTurn.toRequests(pendingTurns, NOW);

        // then
        assertThat(turns).isEmpty();
    }

    @Test
    void 저장되지_않은_말이_없어도_된다() {
        // when
        List<PendingTurnRequest> turns = PendingTurn.toRequests(null, NOW);

        // then
        assertThat(turns).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[null]", "[{\"content\":\"가\",\"at\":1}]",
            "[{\"id\":\"" + FIRST_ID + "\",\"content\":\" \",\"at\":1}]",
            "[{\"id\":\"" + FIRST_ID + "\",\"content\":\"가\"}]"
    })
    void 형식이_다른_말은_거절한다(String turnsJson) {
        // given
        List<PendingTurn> pendingTurns = read(turnsJson);

        // when / then
        assertThatThrownBy(() -> PendingTurn.toRequests(pendingTurns, NOW))
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_MESSAGES);
    }

    @Test
    void 같은_말이_두_번_오면_거절한다() {
        // given
        List<PendingTurn> pendingTurns = turns(turn(FIRST_ID, "가", NOW), turn(FIRST_ID, "가", NOW));

        // when / then
        assertThatThrownBy(() -> PendingTurn.toRequests(pendingTurns, NOW))
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_MESSAGES);
    }

    private List<PendingTurn> turns(String... turnJsons) {
        String turnsJson = "[" + String.join(",", turnJsons) + "]";
        return read(turnsJson);
    }

    private List<PendingTurn> read(String turnsJson) {
        return jsonMapper.readValue(turnsJson, new TypeReference<>() { });
    }

    private static String turn(String id, String content, Instant at) {
        return "{\"id\":\"%s\",\"content\":\"%s\",\"at\":%d}".formatted(id, content, at.toEpochMilli());
    }
}
