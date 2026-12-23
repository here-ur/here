package ur.here.report.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import ur.here.common.jpa.AssignedIdEntity;
import ur.here.report.domain.enums.ChoiceKind;

/**
 * 하루 활동 기록(activity_days, 리포트 숫자).
 * 같은 기간 규칙을 활동 선택(activity_choices, 날짜별 표정 등)과 연습 기록(practice_events)에도 쓴다.
 */
@Entity
@Table(name = "activity_days")
@IdClass(ActivityDay.Key.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class ActivityDay extends AssignedIdEntity<ActivityDay.Key> {

    /** 활동 기록 보관 일수(한국 날짜 기준, 개인정보 처리방침과 같아야 함) */
    public static final int KEEP_DAYS = 365;
    /**
     * 표정(하늘) 고르기 허락 설정(on/off)이 저장되는 활동 선택 종류.
     * 날짜와 상관없는 설정이라 1970-01-01로 한 줄만 저장돼서, 보관 기간 정리에서 뺀다(빼지 않으면 매일 지워짐).
     */
    public static final String MOOD_CONSENT_CHOICE_KIND = ChoiceKind.SKY.getCode();

    static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Id
    private LocalDate day;

    /** 그날의 숫자(JSON) */
    @JdbcTypeCode(SqlTypes.JSON)
    private DayStats stats;

    @Column(name = "updated_at")
    private Instant updatedAt;

    private ActivityDay(UUID userId, DayStats stats, Instant now) {
        this.userId = userId;
        this.day = stats.getDate();
        this.stats = stats;
        this.updatedAt = now;
    }

    public static ActivityDay create(UUID userId, DayStats stats, Instant now) {
        return new ActivityDay(userId, stats, now);
    }

    /** 새로 받은 숫자를 저장된 숫자와 합친다 */
    public void merge(DayStats received, Instant now) {
        this.stats = stats.mergeWith(received);
        this.updatedAt = now;
    }

    @Override
    public Key getId() {
        return new Key(userId, day);
    }

    /** 이 시각의 한국 날짜 */
    public static LocalDate today(Instant now) {
        return now.atZone(KOREA).toLocalDate();
    }

    /** 이 날짜보다 앞선 날의 활동 기록은 보관 기간이 끝났다(오늘 한국 날짜 - 365일) */
    public static LocalDate expiredBefore(Instant now) {
        return today(now).minusDays(KEEP_DAYS);
    }

    /** 기본키(회원 ID + 날짜) */
    @Getter
    @EqualsAndHashCode
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private UUID userId;
        private LocalDate day;
    }
}
