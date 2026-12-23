package ur.here.report.infrastructure.jpa;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ur.here.report.domain.PracticeEvent;

public interface PracticeEventJpaRepository extends JpaRepository<PracticeEvent, PracticeEvent.Key> {

    List<PracticeEvent> findByUserIdAndDayGreaterThanEqualOrderByDay(UUID userId, LocalDate firstDay);
}
