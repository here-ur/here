package ur.here.voice.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/**
 * 음성 사용 한도(통화 한 번, 하루, 한 달). 한 줄짜리 설정 테이블(voice_usage_limits)이며,
 * 관리 화면에서만 바꾼다(앱은 읽기만 해서 @Immutable).
 */
@Entity
@Table(name = "voice_usage_limits")
@Immutable
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class VoiceUsageLimits {

    private static final short SINGLE_ROW_ID = 1;
    private static final int DEFAULT_RESERVATION_SECONDS = 60;
    private static final int DEFAULT_PREPARATION_SECONDS = 20;

    @Id
    private short id;

    @Column(name = "per_call_seconds")
    private int perCallSeconds;

    @Column(name = "per_day_seconds")
    private int perDaySeconds;

    @Column(name = "per_month_seconds")
    private int perMonthSeconds;

    @Column(name = "reservation_seconds")
    private int reservationSeconds;

    @Column(name = "preparation_seconds")
    private int preparationSeconds;

    /** 관리 화면에서 마지막으로 바꾼 시각 */
    @Column(name = "updated_at")
    private Instant updatedAt;

    private VoiceUsageLimits(int perCall, int perDay, int perMonth) {
        if (perCall <= 0 || perDay < perCall || perMonth < perDay) {
            throw new IllegalArgumentException("invalid voice usage limits");
        }
        this.id = SINGLE_ROW_ID;
        this.perCallSeconds = perCall;
        this.perDaySeconds = perDay;
        this.perMonthSeconds = perMonth;
        this.reservationSeconds = DEFAULT_RESERVATION_SECONDS;
        this.preparationSeconds = DEFAULT_PREPARATION_SECONDS;
    }

    /** 초 단위 한도로 만든다(테스트용. 실제 값은 DB에서 읽음) */
    public static VoiceUsageLimits ofSeconds(int perCall, int perDay, int perMonth) {
        return new VoiceUsageLimits(perCall, perDay, perMonth);
    }

    /** 통화 한 번 한도 */
    public Duration getPerCall() {
        return Duration.ofSeconds(perCallSeconds);
    }

    /** 하루 한도 */
    public Duration getPerDay() {
        return Duration.ofSeconds(perDaySeconds);
    }

    /** 한 달 한도 */
    public Duration getPerMonth() {
        return Duration.ofSeconds(perMonthSeconds);
    }

    /** 예약 유지 시간 */
    public Duration getReservation() {
        return Duration.ofSeconds(reservationSeconds);
    }

    /** 통화 시작이 확인될 때까지 기다리는 시간 */
    public Duration getPreparation() {
        return Duration.ofSeconds(preparationSeconds);
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
