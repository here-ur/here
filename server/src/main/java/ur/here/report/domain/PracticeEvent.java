package ur.here.report.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ur.here.common.jpa.AssignedIdEntity;
import ur.here.report.domain.dto.PracticeRequest;

/**
 * 연습 기록(practice_events). 무엇을 했는지만 남기고 고치지 않는다.
 */
@Entity
@Table(name = "practice_events")
@IdClass(PracticeEvent.Key.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class PracticeEvent extends AssignedIdEntity<PracticeEvent.Key> {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Id
    private LocalDate day;

    @Id
    @Column(name = "practice_id")
    private String practiceId;

    /** done, later, closed */
    @Id
    private String action;

    private PracticeEvent(UUID userId, PracticeRequest practiceRequest) {
        this.userId = userId;
        this.day = practiceRequest.getDay();
        this.practiceId = practiceRequest.getPracticeId();
        this.action = practiceRequest.getAction();
    }

    public static PracticeEvent create(UUID userId, PracticeRequest practiceRequest) {
        return new PracticeEvent(userId, practiceRequest);
    }

    @Override
    public Key getId() {
        return new Key(userId, day, practiceId, action);
    }

    /** 기본키(모든 칸) */
    @Getter
    @EqualsAndHashCode
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private UUID userId;
        private LocalDate day;
        private String practiceId;
        private String action;
    }
}
