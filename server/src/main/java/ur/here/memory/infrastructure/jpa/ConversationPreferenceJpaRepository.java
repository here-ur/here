package ur.here.memory.infrastructure.jpa;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ur.here.memory.domain.ConversationPreference;

public interface ConversationPreferenceJpaRepository
        extends JpaRepository<ConversationPreference, ConversationPreference.Key> {

    // 회원의 선호 근거 전부
    List<ConversationPreference> findByUserId(UUID userId);

    // 회원의 선호를 모두 지운다
    @Modifying
    @Query("delete from ConversationPreference p where p.userId = :userId")
    int deleteAllByUserId(@Param("userId") UUID userId);
}
