package ur.here.common.quota;

import org.springframework.data.jpa.repository.JpaRepository;

interface RequestLimitJpaRepository extends JpaRepository<RequestLimit, String> {
}
