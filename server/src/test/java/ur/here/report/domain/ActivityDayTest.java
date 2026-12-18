package ur.here.report.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ActivityDayTest {

    @Test
    void 활동_기록은_한국_날짜로_365일이_지나면_지운다() {
        // given: UTC로는 18일 15:30, 한국 날짜로는 19일 00:30
        Instant now = Instant.parse("2026-12-18T15:30:00Z");

        // when
        LocalDate expiredBefore = ActivityDay.expiredBefore(now);

        // then: 한국 날짜 2026-12-19에서 365일 전
        assertThat(expiredBefore).isEqualTo(LocalDate.parse("2025-12-19"));
    }

    @Test
    void 표정_고르기_허락_설정은_보관_기간_정리에서_뺀다() {
        // given / when / then: 날짜 없는 설정이라 1970-01-01로 저장된다(예전 DB 함수와 같은 kind)
        assertThat(ActivityDay.MOOD_CONSENT_CHOICE_KIND).isEqualTo("sky");
    }
}
