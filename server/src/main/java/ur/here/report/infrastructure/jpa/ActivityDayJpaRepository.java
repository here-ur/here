package ur.here.report.infrastructure.jpa;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import ur.here.report.domain.ActivityDay;

// 활동 선택·연습 기록 지우기와 회원 잠금도 여기에 모아 둔다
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

    @Modifying
    @Query(value = "delete from public.activity_days where user_id = :userId", nativeQuery = true)
    int deleteDaysOf(@Param("userId") UUID userId);

    @Modifying
    @Query(value = "delete from public.activity_choices where user_id = :userId", nativeQuery = true)
    int deleteChoicesOf(@Param("userId") UUID userId);

    @Modifying
    @Query(value = "delete from public.practice_events where user_id = :userId", nativeQuery = true)
    int deletePracticeEventsOf(@Param("userId") UUID userId);

    // 회원 단위 advisory lock(트랜잭션 종료 시 해제). 활동 기록 저장과 삭제에만 쓰는 키
    @Query(value = "select 1 from (select pg_advisory_xact_lock(hashtextextended(cast(:userId as text), 16))) l", nativeQuery = true)
    int lockMember(@Param("userId") UUID userId);

    List<ActivityDay> findByUserIdAndDayGreaterThanEqualOrderByDay(UUID userId, LocalDate firstDay);
}
