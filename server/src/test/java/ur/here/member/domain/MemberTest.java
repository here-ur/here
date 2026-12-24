package ur.here.member.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ur.here.member.domain.enums.Gender;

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

    @Test
    void 탈퇴를_신청하고_7일이_되기_전에는_취소할_수_있다() {
        // given
        Member member = Member.of(UUID.randomUUID());
        member.withdraw(now.minus(Duration.ofDays(7)).plusMillis(1));

        // when
        member.cancelWithdrawal(now);

        // then
        assertThat(member.isWithdrawn()).isFalse();
    }

    @Test
    void 탈퇴를_신청하고_7일이_되면_취소할_수_없다() {
        // given
        Member member = Member.of(UUID.randomUUID());
        member.withdraw(now.minus(Duration.ofDays(7)));

        // when / then
        assertThatThrownBy(() -> member.cancelWithdrawal(now)).hasMessage("WITHDRAWAL_EXPIRED");
        assertThat(member.isWithdrawn()).isTrue();
    }

    @Test
    void 만_14세가_되는_생일부터_가입할_수_있다() {
        // given: 한국 날짜로 2026-12-18
        Member member = Member.of(UUID.randomUUID());

        // when
        member.enterBasics(Gender.FEMALE, LocalDate.of(2012, 12, 18), now);

        // then
        assertThat(member.getBirthDate()).isEqualTo(LocalDate.of(2012, 12, 18));
    }

    @Test
    void 만_14세_생일_하루_전에는_저장하지_않는다() {
        // given
        Member member = Member.of(UUID.randomUUID());

        // when / then
        assertThatThrownBy(() -> member.enterBasics(Gender.FEMALE, LocalDate.of(2012, 12, 19), now)).hasMessage("UNDER_AGE");
        assertThat(member.getBirthDate()).isNull();
    }

    @Test
    void 나이는_한국_날짜로_센다() {
        // given: UTC로는 12월 17일이지만 한국은 이미 18일
        Instant koreanMorning = Instant.parse("2026-12-17T15:00:00Z");
        Member member = Member.of(UUID.randomUUID());

        // when
        member.enterBasics(Gender.MALE, LocalDate.of(2012, 12, 18), koreanMorning);

        // then
        assertThat(member.getGender()).isEqualTo(Gender.MALE);
    }

    @Test
    void 평년에는_2월_29일생이_2월_28일에_나이가_든다() {
        // given
        Instant february28 = Instant.parse("2026-02-28T03:00:00Z");
        Member member = Member.of(UUID.randomUUID());

        // when
        member.enterBasics(Gender.MALE, LocalDate.of(2012, 2, 29), february28);

        // then
        assertThat(member.getBirthDate()).isEqualTo(LocalDate.of(2012, 2, 29));
    }

    @Test
    void 오늘보다_뒤이거나_1900년_이전인_생일은_받지_않는다() {
        // given
        Member member = Member.of(UUID.randomUUID());

        // when / then
        assertThatThrownBy(() -> member.enterBasics(Gender.MALE, LocalDate.of(2026, 12, 19), now)).hasMessage("INVALID_BASICS");
        assertThatThrownBy(() -> member.enterBasics(Gender.MALE, LocalDate.of(1899, 12, 31), now)).hasMessage("INVALID_BASICS");
    }
}
