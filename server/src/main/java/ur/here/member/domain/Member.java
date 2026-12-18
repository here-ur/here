package ur.here.member.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.member.domain.enums.Gender;

/**
 * 회원(members). 로그인 계정(auth.users)에 딸리고, 계정을 지우면 함께 지워진다.
 */
@Entity
@Table(name = "members")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class Member {

    /** 탈퇴 신청 뒤 이 기간 안에 다시 로그인하면 취소할 수 있다. 지나면 탈퇴가 확정돼 로그인을 막는다 */
    public static final Duration WITHDRAWAL_GRACE = Duration.ofDays(7);
    /** 탈퇴 확정 뒤 데이터를 보관하는 햇수(개인정보 처리방침과 같아야 함). 지나면 계정과 데이터를 지운다 */
    public static final int KEEP_YEARS_AFTER_FINAL = 1;
    /** 탈퇴 확정 때 로그인을 막는 햇수(사실상 영구) */
    public static final int BAN_YEARS = 100;

    @Id
    @Column(name = "user_id")
    private UUID userId;

    /** 초대한 회원(예전 초대코드 가입. 지금은 초대 가입을 막아 둠) */
    @Column(name = "invited_by")
    private UUID invitedBy;

    @Column(name = "joined_at")
    private Instant joinedAt;

    /** 친구 목록에 보이는 이름 */
    private String nickname;

    private Gender gender;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    /** 성별·생년월일을 물어야 하는 회원인지(이 기능 전에 가입한 회원은 false) */
    @Column(name = "basics_required")
    private boolean basicsRequired;

    @Column(name = "withdrawn_at")
    private Instant withdrawnAt;

    private Member(UUID userId) {
        this.userId = Objects.requireNonNull(userId, "userId");
    }

    public static Member of(UUID userId) {
        return new Member(userId);
    }

    /** 이 시각 이전(포함)에 탈퇴를 신청한 회원은 탈퇴가 확정됐다 */
    public static Instant withdrawalFinalizedBefore(Instant now) {
        return now.minus(WITHDRAWAL_GRACE);
    }

    /** 이 시각 이전(포함)에 탈퇴를 신청한 회원은 보관 기간이 끝나 지운다(확정 7일 + 1년, 달력 기준) */
    public static Instant purgeBefore(Instant now) {
        ZonedDateTime utc = now.atZone(ZoneOffset.UTC);
        ZonedDateTime cutoff = utc.minusYears(KEEP_YEARS_AFTER_FINAL).minus(WITHDRAWAL_GRACE);
        return cutoff.toInstant();
    }

    /** 탈퇴 확정 때 로그인 차단을 이 시각까지 건다 */
    public static Instant bannedUntil(Instant now) {
        ZonedDateTime utc = now.atZone(ZoneOffset.UTC);
        return utc.plusYears(BAN_YEARS).toInstant();
    }

    public boolean isWithdrawn() {
        return withdrawnAt != null;
    }

    public void withdraw(Instant at) {
        if (isWithdrawn()) {
            return;
        }
        this.withdrawnAt = Objects.requireNonNull(at, "at");
    }
}
