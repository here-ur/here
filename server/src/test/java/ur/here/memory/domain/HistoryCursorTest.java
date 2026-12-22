package ur.here.memory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

class HistoryCursorTest {

    private static final String TIME = "2026-12-15T03:00:00.123456Z";
    private static final String ID = "0f0e0d0c-0b0a-4908-8706-050403020100";

    @Test
    void 위치가_없거나_비어_있으면_첫_쪽이다() {
        // given / when / then
        assertThat(HistoryCursor.parse(null, null)).isEmpty();
        assertThat(HistoryCursor.parse("", "")).isEmpty();
    }

    @Test
    void 시각은_마이크로초까지_그대로_읽는다() {
        // given
        HistoryCursor expected = HistoryCursor.of(Instant.parse(TIME), UUID.fromString(ID));

        // when / then
        assertThat(HistoryCursor.parse(TIME, ID)).contains(expected);
    }

    @Test
    void 이관_전_시각_표기도_같은_위치로_읽는다() {
        // given / when / then
        assertThat(HistoryCursor.parse("2026-12-15T03:00:00.123456+00:00", ID)).isEqualTo(HistoryCursor.parse(TIME, ID));
    }

    @Test
    void 시각과_ID_중_하나만_있으면_받지_않는다() {
        // given / when / then
        assertInvalid(TIME, null);
        assertInvalid(null, ID);
    }

    @Test
    void 시각이나_ID_형식이_틀리면_받지_않는다() {
        // given / when / then
        assertInvalid("어제", ID);
        assertInvalid(TIME, "1-1-1-1-1");
    }

    private void assertInvalid(String at, String id) {
        assertThatThrownBy(() -> HistoryCursor.parse(at, id))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_HISTORY_CURSOR));
    }
}
