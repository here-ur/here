package ur.here.report.infrastructure.jpa;

import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import ur.here.report.domain.ActivityDay;

// 활동 선택·연습 기록은 지우기만 해서 엔티티를 따로 두지 않고 여기서 함께 지운다
public interface ActivityDayJpaRepository extends JpaRepository<ActivityDay, ActivityDay.Key> {

    @Transactional
    @Modifying
    @Query(value = "delete from public.activity_days where day < :day", nativeQuery = true)
    int deleteDaysBefore(@Param("day") LocalDate day);

    @Transactional
    @Modifying
    @Query(value = "delete from public.activity_choices where day < :day and kind <> :keptKind", nativeQuery = true)
    int deleteChoicesBefore(@Param("day") LocalDate day, @Param("keptKind") String keptKind);

    @Transactional
    @Modifying
    @Query(value = "delete from public.practice_events where day < :day", nativeQuery = true)
    int deletePracticeEventsBefore(@Param("day") LocalDate day);
}
