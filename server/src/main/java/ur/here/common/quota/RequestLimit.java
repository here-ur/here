package ur.here.common.quota;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/**
 * 요청 종류별 횟수 한도(request_limits). 관리 화면에서만 바꾼다(앱은 읽기만 해서 @Immutable).
 */
@Entity
@Table(name = "request_limits")
@Immutable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
class RequestLimit {

    @Id
    private String resource;

    @Column(name = "per_minute")
    private int perMinute;

    /** 비어 있으면 하루 한도 없음 */
    @Column(name = "per_day")
    private Integer perDay;

    /** 관리 화면에서 마지막으로 바꾼 시각 */
    @Column(name = "updated_at")
    private Instant updatedAt;

    boolean hasDailyLimit() {
        return perDay != null;
    }
}
