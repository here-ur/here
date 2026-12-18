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
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 하루 활동 기록(activity_days, 리포트 숫자).
 * 숫자 묶음(stats, jsonb)은 형식을 정해야 해서 리포트 API를 옮길 때 매핑한다.
 * 같은 기간 규칙을 활동 선택(activity_choices, 날짜별 표정 등)과 연습 기록(practice_events)에도 쓴다.
 */
@Entity
@Table(name = "activity_days")
@IdClass(ActivityDay.Key.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class ActivityDay {

    /** 활동 기록 보관 일수(한국 날짜 기준, 개인정보 처리방침과 같아야 함) */
    public static final int KEEP_DAYS = 365;
    /**
     * 표정(하늘) 고르기 허락 설정(on/off)이 저장되는 활동 선택 종류.
     * 날짜와 상관없는 설정이라 1970-01-01로 한 줄만 저장돼서, 보관 기간 정리에서 뺀다(빼지 않으면 매일 지워짐).
     */
    public static final String MOOD_CONSENT_CHOICE_KIND = "sky";

    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Id
    private LocalDate day;

    @Column(name = "updated_at")
    private Instant updatedAt;

    /** 이 날짜보다 앞선 날의 활동 기록은 보관 기간이 끝났다(오늘 한국 날짜 - 365일) */
    public static LocalDate expiredBefore(Instant now) {
        LocalDate today = now.atZone(KOREA).toLocalDate();
        return today.minusDays(KEEP_DAYS);
    }

    /** 기본키(회원 ID + 날짜) */
    @EqualsAndHashCode
    @NoArgsConstructor
    public static class Key implements Serializable {
        private UUID userId;
        private LocalDate day;
    }
}
