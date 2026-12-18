package ur.here.member.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class MemberTest {

    private final Instant now = Instant.parse("2026-12-18T03:00:00Z");

    @Test
    void 탈퇴_신청_7일이_지나면_확정된다() {
        // given / when
        Instant cutoff = Member.withdrawalFinalizedBefore(now);

        // then
        assertThat(cutoff).isEqualTo(Instant.parse("2026-12-11T03:00:00Z"));
    }

    @Test
    void 탈퇴_확정_뒤_1년이_지나면_지운다() {
        // given / when: 신청 기준 1년 7일(달력 기준)
        Instant cutoff = Member.purgeBefore(now);

        // then
        assertThat(cutoff).isEqualTo(Instant.parse("2025-12-11T03:00:00Z"));
    }

    @Test
    void 윤년이_껴도_달력_기준_1년이다() {
        // given: 2028년은 윤년(2월 29일 포함)
        Instant afterLeapDay = Instant.parse("2028-03-10T00:00:00Z");

        // when
        Instant cutoff = Member.purgeBefore(afterLeapDay);

        // then: 365일이 아니라 달력으로 1년(+7일) 전
        assertThat(cutoff).isEqualTo(Instant.parse("2027-03-03T00:00:00Z"));
    }

    @Test
    void 탈퇴_확정_때_100년_동안_로그인을_막는다() {
        // given / when / then
        assertThat(Member.bannedUntil(now)).isEqualTo(Instant.parse("2126-12-18T03:00:00Z"));
    }
}
