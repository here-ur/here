package ur.here.member.infrastructure;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ur.here.member.domain.Member;

interface MemberJpaRepository extends JpaRepository<Member, UUID> {
}
