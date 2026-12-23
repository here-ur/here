package ur.here.report.infrastructure.jpa;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ur.here.report.domain.ActivityChoice;

public interface ActivityChoiceJpaRepository extends JpaRepository<ActivityChoice, ActivityChoice.Key> {

    // firstDay부터의 선택. settingKind는 날짜와 상관없는 설정이라 늘 포함한다
    @Query("""
            select c from ActivityChoice c
            where c.userId = :userId and (c.day >= :firstDay or c.kind = :settingKind)
            order by c.day, c.kind""")
    List<ActivityChoice> findChoicesFrom(@Param("userId") UUID userId, @Param("firstDay") LocalDate firstDay,
            @Param("settingKind") String settingKind);
}
