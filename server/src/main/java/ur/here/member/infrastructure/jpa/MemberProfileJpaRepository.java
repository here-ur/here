package ur.here.member.infrastructure.jpa;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ur.here.member.domain.MemberProfile;

public interface MemberProfileJpaRepository extends JpaRepository<MemberProfile, UUID> {
}
