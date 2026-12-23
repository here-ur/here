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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import ur.here.common.jpa.AssignedIdEntity;
import ur.here.report.domain.dto.ChoiceRequest;

/**
 * 활동 선택(activity_choices): 날짜별 표정, 이야기 씨앗, 표정 고르기 허락 설정. 종류와 날짜마다 한 줄이다.
 */
@Entity
@Table(name = "activity_choices")
@IdClass(ActivityChoice.Key.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class ActivityChoice extends AssignedIdEntity<ActivityChoice.Key> {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    /** ChoiceKind의 code. 기본키에는 변환기를 쓸 수 없어 글자로 둔다 */
    @Id
    private String kind;

    @Id
    private LocalDate day;

    /** 고른 값(JSON): 글자, 숫자 또는 null */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "\"value\"")
    private String value;

    /** 고른 시각(ms, 기기 기준) */
    @Column(name = "changed_at")
    private long changedAt;

    private ActivityChoice(UUID userId, ChoiceRequest choiceRequest) {
        this.userId = userId;
        this.kind = choiceRequest.getKind().getCode();
        this.day = choiceRequest.getDay();
        this.value = choiceRequest.getValue();
        this.changedAt = choiceRequest.getChangedAt();
    }

    public static ActivityChoice create(UUID userId, ChoiceRequest choiceRequest) {
        return new ActivityChoice(userId, choiceRequest);
    }

    /** 더 늦게 고른 값일 때만 바꾼다(여러 기기에서 고른 순서대로) */
    public void changeIfNewer(ChoiceRequest choiceRequest) {
        if (choiceRequest.getChangedAt() <= changedAt) {
            return;
        }
        this.value = choiceRequest.getValue();
        this.changedAt = choiceRequest.getChangedAt();
    }

    @Override
    public Key getId() {
        return new Key(userId, kind, day);
    }

    /** 기본키(회원 ID + 종류 + 날짜) */
    @Getter
    @EqualsAndHashCode
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private UUID userId;
        private String kind;
        private LocalDate day;
    }
}
