package ur.here.member.infrastructure.jpa;

import jakarta.persistence.QueryHint;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.transaction.annotation.Transactional;
import ur.here.member.domain.Member;

public interface MemberJpaRepository extends JpaRepository<Member, UUID> {

    // 로그인 확인용 조회(요청마다 불림). 읽기 전용, Next의 requireMember와 같은 5초 제한
    @Transactional(readOnly = true)
    @QueryHints(@QueryHint(name = "jakarta.persistence.query.timeout", value = "5000"))
    Optional<Member> findByUserId(UUID userId);
}
